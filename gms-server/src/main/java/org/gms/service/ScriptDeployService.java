package org.gms.service;

import lombok.extern.slf4j.Slf4j;
import org.gms.exception.BizException;
import org.gms.scripting.lowcode.FlowModel;
import org.gms.scripting.lowcode.ScriptEmitter;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 脚本统一写服务：低代码 deploy 与在线文本编辑器共用同一把写锁与 expectedHash 乐观锁。
 *
 * <p>流程（失败即回滚）：校验 expectedHash → 备份 → 写 staging（UTF-8 无 BOM）→ 校验 staging
 * → ATOMIC_MOVE 原子替换 → git add+commit → audit log。
 * 脚本是外部目录文件（pom 无 resources，RuntimePaths 运行时探测），不在 jar 内，
 * 因此"改 jar 内脚本"不适用——本服务即"外挂目录安全替换"的正确实现。</p>
 *
 * <p>热更语义：NPC/Quest/Item 不主动清 GraalJS 引擎缓存，依赖 dispose → resetContext
 * 在"下次对话时生效"（NPCScriptManager.java:247-260 / QuestScriptManager.java:190-195），
 * 零侵入、无并发风险；event/portal/map 由 Controller 复用现有 GM reload。</p>
 */
@Slf4j
@Service
public class ScriptDeployService {
    private static final Path BASE = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
    private static final Set<String> ALLOWED_DIRS = Set.of("scripts", "scripts-zh-CN");
    private static final Path BACKUP_ROOT = BASE.resolve("backups").resolve("lowcode");
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final int BACKUP_KEEP_DAYS = 7;

    /** 进程内按路径串行化同一脚本的写操作。 */
    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    /** 部署结果，返回给前端展示。 */
    public static class DeployResult {
        public boolean deployed;
        public String targetPath;
        public String previousHash;
        public String newHash;
        public String backupPath;
        public String generatedJs;
        public String gitCommit;
        public String strategy = "next-npc-talk"; // 下次 NPC 对话时生效
        public List<String> warnings = new ArrayList<>();
    }

    /** 仅生成 JS 预览，不落盘。 */
    public String preview(FlowModel model) {
        return ScriptEmitter.emit(model);
    }

    /** 低代码部署：模型 → JS → 安全替换。previewOnly 时只返回生成内容。 */
    public DeployResult deploy(FlowModel model, String relativePath, String expectedHash, boolean previewOnly) {
        String js = ScriptEmitter.emit(model);
        DeployResult r = new DeployResult();
        r.generatedJs = js;
        r.targetPath = relativePath;
        Path target = resolveScriptPath(relativePath);
        if (previewOnly) {
            r.deployed = false;
            r.warnings.add("预览模式：未写入磁盘，未 reload");
            return r;
        }
        writeAtomic(target, js, expectedHash, r);
        return r;
    }

    /** 直接部署 JS 文本（在线编辑器 / 高级用户）。 */
    public DeployResult deployRaw(String relativePath, String content, String expectedHash, boolean previewOnly) {
        DeployResult r = new DeployResult();
        r.targetPath = relativePath;
        r.generatedJs = content;
        Path target = resolveScriptPath(relativePath);
        if (previewOnly) {
            r.deployed = false;
            r.warnings.add("预览模式：未写入磁盘，未 reload");
            return r;
        }
        writeAtomic(target, content, expectedHash, r);
        return r;
    }

    /** 供在线文本编辑器复用：写文件（带乐观锁 + 备份 + 原子替换）。兼容原 writeFile 语义。 */
    public void writeTextFile(Path target, String content, String expectedHash) {
        DeployResult r = new DeployResult();
        r.targetPath = BASE.relativize(target).toString().replace('\\', '/');
        writeAtomic(target, content, expectedHash, r);
    }

    public void createNew(String directory, String filename, String content) throws IOException {
        ManagedScripts.validateName(filename);
        if (content == null || content.isBlank() || !content.contains("function ")) {
            throw new BizException("新建脚本须包含函数定义");
        }
        Path target = scriptRoot().resolve(directory).resolve(filename).normalize();
        ManagedScripts.check(BASE, target);
        Files.createDirectories(target.getParent());
        Files.writeString(target, content, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
    }

    /** 计算文件当前 hash（供前端读取时回填 expectedHash）。 */
    public String currentHash(String relativePath) {
        Path p = resolveScriptPath(relativePath);
        return hashOf(p);
    }

    /** 脚本根目录（scripts + scripts-zh-CN 的父目录），供 Controller 新建/另存定位。 */
    public static Path scriptRoot() {
        // user.dir = gms-server（RuntimePaths/CLAUDE.md 约定），脚本根为其下 scripts-zh-CN
        return BASE.resolve("scripts-zh-CN").normalize();
    }

    /** 删除前先备份到 backups/lowcode，再删除工作区文件（git 由调用方提交）。 */
    public void backupThenDelete(Path target, String expectedHash) {
        ManagedScripts.check(BASE, target);
        ReentrantLock lock = locks.computeIfAbsent(target.toString(), k -> new ReentrantLock());
        lock.lock();
        try {
            String hash = hashOf(target);
            ManagedScripts.checkVersion(expectedHash, hash);
            String rel = BASE.relativize(target).toString().replace('\\', '/');
            Path backup = BACKUP_ROOT.resolve(TS.format(LocalDateTime.now()) + "-DEL-" + hash.substring(0, 8)
                    + "__" + encodePath(rel) + ".bak");
            Files.createDirectories(backup.getParent());
            Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
            Files.delete(target);
            log.info("[LowCode] deleted {} backup={}", rel, backup.getFileName());
            gitCommitAndAdd(rel, hash.substring(0, 8), "deleted");
        } catch (IOException e) {
            log.error("[LowCode] delete failed {}", target, e);
            throw new BizException("删除失败: " + e.getMessage());
        } finally {
            lock.unlock();
        }
    }

    /** 静态 hash 计算，供 FileController 等复用。 */
    public static String hashOf(Path p) {
        if (p == null || !Files.exists(p)) return "";
        try {
            byte[] data = Files.readAllBytes(p);
            byte[] md = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : md) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new BizException("读取文件 hash 失败: " + e.getMessage());
        }
    }

    // ---------------- 核心原子写 ----------------
    private void writeAtomic(Path target, String content, String expectedHash, DeployResult r) {
        ManagedScripts.check(BASE, target);
        ReentrantLock lock = locks.computeIfAbsent(target.toString(), k -> new ReentrantLock());
        lock.lock();
        Path backup = null;
        Path staging = null;
        try {
            if (!Files.exists(target)) throw new BizException("目标脚本不存在: " + r.targetPath);
            byte[] current = Files.readAllBytes(target);
            // The editor writes UTF-8. Never silently transcode a legacy file read in fallback mode.
            try {
                StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(current));
            } catch (java.nio.charset.CharacterCodingException invalid) {
                throw new BizException("非 UTF-8 脚本只可查看，请先备份并核对文件编码");
            }
            String currentHash = sha256(current);
            r.previousHash = currentHash;
            ManagedScripts.checkVersion(expectedHash, currentHash);

            // 1) 备份
            String gitCommit = shortGitHead();
            backup = BACKUP_ROOT.resolve(TS.format(LocalDateTime.now()) + "-" + currentHash.substring(0, 8)
                    + "-" + gitCommit + "__" + encodePath(r.targetPath) + ".bak");
            Files.createDirectories(backup.getParent());
            Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
            r.backupPath = BASE.relativize(backup).toString().replace('\\', '/');

            // 2) staging（同目录，保证 ATOMIC_MOVE 可用；UTF-8 无 BOM）
            staging = target.resolveSibling(target.getFileName() + ".staging-" + UUID.randomUUID());
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF)
                throw new BizException("生成内容含 UTF-8 BOM，已拒绝写入");
            Files.write(staging, bytes);

            // 3) staging 校验：入口函数存在（ GraalJS 可 parse 由后续 golden 测试覆盖）
            verifyStaging(staging, bytes);

            // 4) 原子替换
            try {
                Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                r.warnings.add("ATOMIC_MOVE 不可用，退化为 REPLACE_EXISTING");
                Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
            }
            staging = null;
            r.newHash = sha256(Files.readAllBytes(target));
            r.deployed = true;

            // 5) git 自动提交
            r.gitCommit = gitCommitAndAdd(r.targetPath, currentHash.substring(0, 8), r.newHash.substring(0, 8));

            // 6) 清理过期备份
            cleanupOldBackups();
            log.info("[LowCode] deployed {} {}→{} backup={} git={}", r.targetPath,
                    currentHash.substring(0, 8), r.newHash.substring(0, 8), r.backupPath, r.gitCommit);
        } catch (BizException e) {
            rollback(target, backup, r);
            throw e;
        } catch (IOException e) {
            log.error("[LowCode] io error deploying {}", r.targetPath, e);
            rollback(target, backup, r);
            throw new BizException("部署 IO 异常: " + e.getMessage());
        } finally {
            if (staging != null) try { Files.deleteIfExists(staging); } catch (IOException ignore) {}
            lock.unlock();
        }
    }

    private void verifyStaging(Path staging, byte[] bytes) {
        String src = new String(bytes, StandardCharsets.UTF_8);
        if (!src.contains("function ")) throw new BizException("生成脚本缺少函数定义，已拒绝写入");
        if (src.isBlank()) throw new BizException("生成脚本为空，已拒绝写入");
    }

    private void rollback(Path target, Path backup, DeployResult r) {
        try {
            if (backup != null && Files.exists(backup)) {
                Files.copy(backup, target, StandardCopyOption.REPLACE_EXISTING);
                r.warnings.add("已从备份回滚: " + backup.getFileName());
                log.warn("[LowCode] rolled back {} from {}", r.targetPath, backup.getFileName());
            }
        } catch (IOException e) {
            log.error("[LowCode] rollback FAILED for {}", r.targetPath, e);
            r.warnings.add("回滚失败，请手动从备份恢复: " + backup);
        }
    }

    /** 路径解析：仅允许 scripts / scripts-zh-CN 目录，防逃逸（与 FileTreeService.java:109-120 同策略）。 */
    private Path resolveScriptPath(String relative) {
        if (relative == null || relative.isBlank()) throw new BizException("targetPath 不能为空");
        Path p = BASE.resolve(relative).normalize();
        if (!p.startsWith(BASE)) throw new BizException("检测到路径逃逸");
        boolean allowed = ALLOWED_DIRS.stream().anyMatch(d -> p.startsWith(BASE.resolve(d)));
        if (!allowed) throw new BizException("仅允许写入 scripts / scripts-zh-CN 目录");
        ManagedScripts.check(BASE, p);
        return p;
    }

    private String encodePath(String path) {
        return path.replace("\\", "__").replace("/", "__").replace(" ", "_");
    }

    private String sha256(byte[] data) {
        try {
            byte[] md = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : md) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new BizException("sha256 失败: " + e.getMessage());
        }
    }

    private String shortGitHead() {
        try {
            Process p = new ProcessBuilder("git", "rev-parse", "--short", "HEAD")
                    .directory(BASE.toFile()).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            p.waitFor();
            return out.isEmpty() ? "nogit" : out;
        } catch (Exception e) {
            return "nogit";
        }
    }

    public String gitCommitAndAdd(String path, String oldHash, String newHash) {
        try {
            new ProcessBuilder("git", "--literal-pathspecs", "add", "--", path).directory(BASE.toFile())
                    .redirectErrorStream(true).start().waitFor();
            String msg = "lowcode: deploy " + path + " " + oldHash + "->" + newHash;
            Process commit = new ProcessBuilder("git", "--literal-pathspecs", "commit", "--only", "-m", msg, "--", path)
                    .directory(BASE.toFile()).redirectErrorStream(true).start();
            String out = new String(commit.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            commit.waitFor();
            return out.isEmpty() ? "git: no changes" : out.lines().findFirst().orElse("git: committed");
        } catch (Exception e) {
            log.warn("[LowCode] git commit failed (non-fatal)", e);
            return "git: skipped (" + e.getMessage() + ")";
        }
    }

    private void cleanupOldBackups() {
        try {
            if (!Files.exists(BACKUP_ROOT)) return;
            long cutoff = System.currentTimeMillis() - BACKUP_KEEP_DAYS * 24L * 3600 * 1000;
            try (var stream = Files.list(BACKUP_ROOT)) {
                stream.filter(p -> p.getFileName().toString().endsWith(".bak"))
                      .filter(p -> {
                          try { return Files.getLastModifiedTime(p).toMillis() < cutoff; }
                          catch (IOException e) { return false; }
                      })
                      .forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignore) {} });
            }
        } catch (IOException e) {
            log.warn("[LowCode] cleanup backups failed", e);
        }
    }
}
