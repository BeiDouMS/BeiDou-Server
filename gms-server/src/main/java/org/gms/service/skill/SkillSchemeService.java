package org.gms.service.skill;

import com.mybatisflex.core.query.QueryWrapper;
import org.gms.dao.RequiredFilter;
import org.gms.service.skill.SkillSchemeFields.Change;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONWriter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.dao.entity.SkillSchemeDO;
import org.gms.dao.entity.SkillSchemeEntryDO;
import org.gms.dao.mapper.SkillSchemeEntryMapper;
import org.gms.dao.mapper.SkillSchemeMapper;
import org.gms.exception.BizException;
import org.gms.server.StatEffect;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 技改方案管理：第一版（客户端版本）初始化 / 只读锁定 / 复制改版 / diff / 激活。
 *
 * <p>初始化来源为服务端 SkillFactory 已加载的 WZ 技能数据（即「客户端版本」数值的权威镜像），
 * 比裸读客户端 img/nx 更稳且无跨端密钥风险；目录来源写入 source_dir 仅作溯源。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SkillSchemeService {
    private final SkillSchemeMapper schemeMapper;
    private final SkillSchemeEntryMapper entryMapper;
    private final SkillSchemeManager manager;

    public List<SkillSchemeDO> list() {
        List<SkillSchemeDO> all = schemeMapper.selectAll();
        all.sort(Comparator
                .comparing((SkillSchemeDO s) -> s.isBaseline() ? 0 : 1)
                .thenComparing(SkillSchemeDO::getId));
        return all;
    }

    public SkillSchemeDO get(long id) {
        SkillSchemeDO s = schemeMapper.selectOneById(id);
        if (s == null) {
            throw new BizException("skill scheme not found: " + id);
        }
        return s;
    }

    /** 当前是否已初始化第一版。 */
    public SkillSchemeDO baseline() {
        for (SkillSchemeDO s : schemeMapper.selectAll()) {
            if (s.isBaseline()) {
                return s;
            }
        }
        return null;
    }

    /**
     * 初始化「客户端版本」第一版：从 SkillFactory 全量导出每级字段。
     * 幂等：已有基线时拒绝（除非 force=true，重初始化会写入新 content_hash 并使副本提示漂移）。
     */
    @Transactional(rollbackFor = Exception.class)
    public SkillSchemeDO initBaseline(String sourceDir, boolean force) {
        SkillSchemeDO existing = lockSchemes().stream().filter(SkillSchemeDO::isBaseline).findFirst().orElse(null);
        if (existing != null && !force) {
            throw new BizException("客户端版本已存在；重复初始化会覆盖第一版并使所有副本的 diff 基准漂移，禁止重复初始化。确需重建请先删除全部副本或显式 force。");
        }
        if (existing != null) {
            // 重初始化：清旧 baseline 的 entry（副本的 entry 保留，diff 会体现新基线）
            var q = new com.mybatisflex.core.query.QueryWrapper();
            q.where(RequiredFilter.eq("scheme_id", existing.getId()));
            entryMapper.deleteByQuery(q);
        }
        SkillSchemeDO base = existing != null ? existing : SkillSchemeDO.builder()
                .kind("CLIENT_BASELINE")
                .name("客户端版本")
                .locked(1)
                .active(0)
                .build();
        base.setName("客户端版本");
        base.setKind("CLIENT_BASELINE");
        base.setLocked(1);
        base.setBaselineId(null);
        base.setSourceDir(sourceDir);
        Date now = new Date();
        base.setUpdateTime(now);
        if (base.getId() == null) {
            base.setCreateTime(now);
            schemeMapper.insertSelective(base);
        } else {
            schemeMapper.update(base);
        }

        int levels = dumpFactoryInto(base.getId());
        base.setContentHash(UUID.randomUUID().toString().replace("-", ""));
        schemeMapper.update(base);
        log.info("[SkillScheme] baseline initialized: id={} levels={} sourceDir={}",
                base.getId(), levels, sourceDir);
        return base;
    }

    /**
     * 只允许唯一、从未激活且没有副本的基线补缺。与复制和发布保持相同锁顺序。
     * 数据只取未覆盖的技能模板，不接收外部字段值，也不触发在线发布。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Integer> fillBaseline(long schemeId) {
        var headers = lockSchemes();
        if (schemeId <= 0 || headers.size() != 1) throw SkillSchemeFields.error("fillBlocked");
        var base = headers.getFirst();
        if (!base.isBaseline() || !Objects.equals(base.getId(), schemeId)
                || !Objects.equals(base.getActive(), 0) || !Objects.equals(base.getLocked(), 1)
                || base.getBaselineId() != null || base.getParentId() != null) {
            throw SkillSchemeFields.error("fillBlocked");
        }
        var skills = SkillFactory.getSkills();
        if (skills.isEmpty()) throw SkillSchemeFields.error("fillUnavailable");
        var query = QueryWrapper.create().where(RequiredFilter.eq("scheme_id", schemeId)).forUpdate();
        Map<SkillLevel, SkillSchemeEntryDO> existing = new HashMap<>();
        for (var row : entryMapper.selectListByQuery(query)) {
            if (!Objects.equals(row.getSchemeId(), schemeId) || row.getId() == null
                    || row.getSkillId() == null || row.getSkillLevel() == null
                    || existing.put(new SkillLevel(row.getSkillId(), row.getSkillLevel()), row) != null) {
                throw SkillSchemeFields.error("fillUnavailable");
            }
        }
        Date now = new Date();
        int inserted = 0, extended = 0, added = 0;
        for (var skill : skills.values()) {
            int id = skill.getId();
            if (id <= 0) continue;
            for (int level = 1; level <= skill.getMaxLevel(); level++) {
                var effect = skill.getBaseEffect(level);
                if (effect == null) continue;
                var original = snapshotFields(effect);
                var old = existing.get(new SkillLevel(id, level));
                if (old == null) {
                    var row = SkillSchemeEntryDO.builder().schemeId(schemeId).skillId(id).skillLevel(level)
                            .fieldsJson(JSON.toJSONString(original)).createTime(now).updateTime(now).build();
                    if (entryMapper.insertSelective(row) != 1) throw SkillSchemeFields.error("writeFailed");
                    inserted++;
                    added += original.size();
                    continue;
                }
                if (original.isEmpty()) continue;
                var fields = JSON.parseObject(old.getFieldsJson());
                if (fields == null) throw SkillSchemeFields.error("fillUnavailable");
                int before = fields.size();
                original.forEach((key, value) -> {
                    if (!fields.containsKey(key)) fields.put(key, value);
                });
                if (fields.size() == before) continue;
                var patch = SkillSchemeEntryDO.builder().id(old.getId()).updateTime(now)
                        .fieldsJson(JSON.toJSONString(fields, JSONWriter.Feature.WriteNulls)).build();
                if (entryMapper.update(patch) != 1) throw SkillSchemeFields.error("writeFailed");
                extended++;
                added += fields.size() - before;
            }
        }
        if (inserted + extended > 0) {
            base.setContentHash(UUID.randomUUID().toString().replace("-", ""));
            base.setUpdateTime(now);
            saveHeader(base);
        }
        return Map.of("insertedLevels", inserted, "extendedLevels", extended, "addedFields", added);
    }

    /** 把 SkillFactory 当前全部技能等级导出成 entry。返回写入等级数。 */
    private int dumpFactoryInto(long schemeId) {
        int count = 0;
        Date now = new Date();
        for (Map.Entry<Integer, Skill> sk : SkillFactory.getSkills().entrySet()) {
            Skill skill = sk.getValue();
            for (int lv = 1; lv <= skill.getMaxLevel(); lv++) {
                StatEffect e = skill.getBaseEffect(lv);
                if (e == null) {
                    continue;
                }
                Map<String, Object> fields = snapshotFields(e);
                SkillSchemeEntryDO row = SkillSchemeEntryDO.builder()
                        .schemeId(schemeId)
                        .skillId(sk.getKey())
                        .skillLevel(lv)
                        .fieldsJson(JSON.toJSONString(fields))
                        .createTime(now)
                        .updateTime(now)
                        .build();
                entryMapper.insertSelective(row);
                count++;
            }
        }
        return count;
    }

    /**
     * StatEffect → 字段 map（只取 SkillFieldMeta 登记的键，保证 UI/发包/热应用同源）。
     * [字段真实性 2026-12-08] 只写 WZ 原始节点里真实存在的字段：StatEffect 对 WZ 未定义的字段
     * 填 Java/WZ 缺省值（damage=100/attackCount=1/mobCount=1/time=-1/cooltime=0/x=0...），
     * 这些不是技能属性（例：被动"阿基里斯"1120004 的 WZ 只有 hs/x，却被显示伤害100/持续-1000）。
     * 用 e.getRawFields()（loadFromData 收集的 WZ 真实字段名）过滤，缺字段的 key 不写入 → UI 不显示。
     * UI key → WZ 节点名：绝大多数同名；time/cooltime 本身即 WZ 节点名，逐一对应。
     */
    static Map<String, Object> snapshotFields(StatEffect e) {
        Map<String, Object> m = new LinkedHashMap<>();
        java.util.Set<String> raw = e.getRawFields();
        putIfRaw(m, raw, "damage", "damage", e.getDamage());
        putIfRaw(m, raw, "attackCount", "attackCount", e.getAttackCount());
        putIfRaw(m, raw, "mobCount", "mobCount", e.getMobCount());
        putIfRaw(m, raw, "mpCon", "mpCon", (int) e.getMpCon());
        putIfRaw(m, raw, "hpCon", "hpCon", (int) e.getHpCon());
        putIfRaw(m, raw, "time", "time", e.getDuration());
        putIfRaw(m, raw, "cooltime", "cooltime", e.getCooldown());
        putIfRaw(m, raw, "x", "x", e.getX());
        putIfRaw(m, raw, "y", "y", e.getY());
        putIfRaw(m, raw, "matk", "mad", (int) e.getMatk());
        putIfRaw(m, raw, "watk", "pad", (int) e.getWatk());
        putIfRaw(m, raw, "fixdamage", "fixdamage", e.getFixDamage());
        putIfRaw(m, raw, "bulletCount", "BulletCount", (int) e.getBulletCount());
        putIfRaw(m, raw, "bulletConsume", "bulletConsume", (int) e.getBulletConsume());
        return m;
    }

    /** WZ 存在该字段才写入 map（字段名兼容 WZ 常见别名）。 */
    private static void putIfRaw(Map<String, Object> m, java.util.Set<String> raw,
                                 String uiKey, String wzName, Object value) {
        if (raw.contains(wzName) || raw.contains(uiKey)) {
            m.put(uiKey, value);
        }
    }

    /**
     * 复制方案：深拷贝全部 entry。
     * 新方案 baselineId 恒指向第一版（即使从副本再复制），kind=EDITABLE，locked=0。
     */
    @Transactional(rollbackFor = Exception.class)
    public SkillSchemeDO copy(long sourceId, String newName) {
        var schemes = lockSchemes();
        SkillSchemeDO src = requireScheme(schemes, sourceId);
        SkillSchemeDO base = schemes.stream().filter(SkillSchemeDO::isBaseline).findFirst().orElse(null);
        if (base == null) {
            throw new BizException("请先初始化客户端版本");
        }
        Date now = new Date();
        SkillSchemeDO neu = SkillSchemeDO.builder()
                .name(newName != null && !newName.isBlank() ? newName : src.getName() + " 副本")
                .kind("EDITABLE")
                .baselineId(base.getId())
                .parentId(src.getId())
                .active(0)
                .locked(0)
                .sourceDir(src.getSourceDir())
                .remark("复制自 " + src.getName())
                .createTime(now)
                .updateTime(now)
                .build();
        schemeMapper.insertSelective(neu);

        var q = new com.mybatisflex.core.query.QueryWrapper();
        q.where(RequiredFilter.eq("scheme_id", sourceId));
        int copied = 0;
        for (SkillSchemeEntryDO e : entryMapper.selectListByQuery(q)) {
            entryMapper.insertSelective(SkillSchemeEntryDO.builder()
                    .schemeId(neu.getId())
                    .skillId(e.getSkillId())
                    .skillLevel(e.getSkillLevel())
                    .fieldsJson(e.getFieldsJson())
                    .createTime(now)
                    .updateTime(now)
                    .build());
            copied++;
        }
        log.info("[SkillScheme] copied scheme {} -> {} entries={}", sourceId, neu.getId(), copied);
        return neu;
    }

    // 业务写路径统一先按主键升序锁住方案头，随后再读取明细。发布要切掉旧方案，
    // 不能各自先锁目标，再以不同顺序去找当前的激活方案。
    private List<SkillSchemeDO> lockSchemes() {
        return schemeMapper.selectListByQuery(QueryWrapper.create().orderBy("id", true).forUpdate());
    }

    private static SkillSchemeDO requireScheme(List<SkillSchemeDO> schemes, long id) {
        return schemes.stream().filter(s -> Objects.equals(s.getId(), id)).findFirst()
                .orElseThrow(() -> SkillSchemeFields.error("invalidScheme"));
    }

    /** 兼容已有单级编辑请求，保留未提交的字段。 */
    @Transactional(rollbackFor = Exception.class)
    public void updateEntry(long schemeId, int skillId, int level, Map<String, Object> fields) {
        updateEntry(schemeId, skillId, level, fields, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateEntry(long schemeId, int skillId, int level, Map<?, ?> fields, Map<?, ?> before) {
        if (fields == null || fields.isEmpty() || fields.size() > SkillSchemeFields.MAX_CHANGES
                || before != null && !before.keySet().equals(fields.keySet())) {
            throw SkillSchemeFields.error("invalidBatch");
        }
        var changes = new ArrayList<Change>(fields.size());
        for (var entry : fields.entrySet()) {
            if (!(entry.getKey() instanceof String field)) throw SkillSchemeFields.error("invalidBatch");
            changes.add(new Change(skillId, level, field,
                    before == null ? null : SkillSchemeFields.requireInt(before.get(field)),
                    SkillSchemeFields.requireInt(entry.getValue())));
        }
        saveChanges(schemeId, changes, before == null);
    }

    @Transactional(rollbackFor = Exception.class)
    public int batchUpdate(long schemeId, List<Change> changes) {
        return saveChanges(schemeId, changes, false);
    }

    private record SkillLevel(int skillId, int level) {}

    private int saveChanges(long schemeId, List<Change> changes, boolean legacy) {
        if (schemeId <= 0 || changes == null || changes.isEmpty() || changes.size() > SkillSchemeFields.MAX_CHANGES) {
            throw SkillSchemeFields.error("invalidBatch");
        }
        var groups = new TreeMap<SkillLevel, Map<String, Change>>(
                Comparator.comparingInt(SkillLevel::skillId).thenComparingInt(SkillLevel::level));
        for (var change : changes) {
            if (change == null || change.skillId() <= 0 || change.level() <= 0
                    || change.level() > 255 || !legacy && change.before() == null) {
                throw SkillSchemeFields.error("invalidBatch");
            }
            SkillSchemeFields.validate(change.field(), change.after());
            var key = new SkillLevel(change.skillId(), change.level());
            var edits = groups.computeIfAbsent(key, ignored -> new LinkedHashMap<>());
            if (edits.putIfAbsent(change.field(), change) != null) {
                throw SkillSchemeFields.error("duplicateChange", key.skillId(), key.level(), change.field());
            }
        }

        SkillSchemeDO scheme = requireScheme(lockSchemes(), schemeId);
        if (!"EDITABLE".equals(scheme.getKind()) || !Objects.equals(scheme.getLocked(), 0)
                || !Objects.equals(scheme.getActive(), 0)) {
            throw SkillSchemeFields.error("readonly");
        }

        Date now = new Date();
        List<SkillSchemeEntryDO> pending = new ArrayList<>();
        int updated = 0;
        for (var group : groups.entrySet()) {
            SkillLevel key = group.getKey();
            var query = QueryWrapper.create().where(RequiredFilter.eq("scheme_id", schemeId))
                    .and(RequiredFilter.eq("skill_id", key.skillId()))
                    .and(RequiredFilter.eq("skill_level", key.level())).forUpdate();
            var row = entryMapper.selectOneByQuery(query);
            if (row == null || row.getFieldsJson() == null) {
                throw SkillSchemeFields.error("missingEntry", key.skillId(), key.level());
            }
            var fields = JSON.parseObject(row.getFieldsJson());
            boolean changed = false;
            for (var change : group.getValue().values()) {
                if (fields == null || !fields.containsKey(change.field())) {
                    throw SkillSchemeFields.error("missingField", key.skillId(), key.level(), change.field());
                }
                SkillSchemeFields.validate(key.skillId(), fields.containsKey("attackCount"), change.field(), change.after());
                int current = SkillSchemeFields.requireInt(fields.get(change.field()));
                if (change.before() != null && current != change.before()) {
                    throw SkillSchemeFields.error("staleValue", key.skillId(), key.level(), change.field());
                }
                if (current != change.after()) {
                    fields.put(change.field(), change.after());
                    changed = true;
                    updated++;
                }
            }
            if (changed) {
                pending.add(SkillSchemeEntryDO.builder().id(row.getId()).fieldsJson(JSON.toJSONString(fields))
                        .updateTime(now).build());
            }
        }

        // 所有等级通过旧值校验再开始写入。任何明细或方案头写入失败均回滚整批。
        for (var row : pending) {
            if (entryMapper.update(row) != 1) throw SkillSchemeFields.error("writeFailed");
        }
        if (updated > 0) {
            scheme.setUpdateTime(now);
            saveHeader(scheme);
        }
        return updated;
    }

    private void saveHeader(SkillSchemeDO scheme) {
        if (schemeMapper.update(scheme) != 1) throw SkillSchemeFields.error("writeFailed");
    }

    /** 方案完整字段表（skillId → level → 字段值），供等级编辑 UI。 */
    public Map<Integer, Map<Integer, Map<String, Object>>> entries(long schemeId) {
        get(schemeId); // 存在性校验
        return manager.entriesOf(schemeId);
    }

    /** diff（相对第一版）。 */
    public Map<Integer, Map<Integer, Map<String, Object[]>>> diff(long schemeId) {
        SkillSchemeDO s = get(schemeId);
        long baselineId = s.getBaselineId() == null ? s.getId() : s.getBaselineId();
        return manager.diffVsBaseline(s.getId(), baselineId);
    }

    /** 发布前验证完整差异。事务提交成功后再安装内存快照、同步在线角色。 */
    @Transactional(rollbackFor = Exception.class)
    public int activate(long schemeId) {
        return activateLocked(schemeId, null, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public int activate(long schemeId, long expectedActiveId, Object expectedDiff) {
        if (expectedActiveId < 0 || !(expectedDiff instanceof Map<?, ?>)) {
            throw SkillSchemeFields.error("invalidPreview");
        }
        return activateLocked(schemeId, expectedActiveId, expectedDiff);
    }

    private int activateLocked(long schemeId, Long expectedActiveId, Object expectedDiff) {
        var schemes = lockSchemes();
        var target = requireScheme(schemes, schemeId);
        if (!target.isBaseline() && (target.getBaselineId() == null
                || schemes.stream().noneMatch(s -> s.isBaseline() && Objects.equals(s.getId(), target.getBaselineId())))) {
            throw SkillSchemeFields.error("invalidPublish");
        }
        if (expectedActiveId != null) {
            var active = schemes.stream().filter(s -> Objects.equals(s.getActive(), 1)).map(SkillSchemeDO::getId).toList();
            if (expectedActiveId == 0 ? !active.isEmpty() : !active.equals(List.of(expectedActiveId))) {
                throw SkillSchemeFields.error("stalePreview");
            }
        }
        // 预览校验和实际生效使用同一份差异，持锁期间不重复载入两个方案。
        var prepared = expectedActiveId == null ? manager.prepare(target) : manager.prepare(target, expectedDiff);
        Date now = new Date();
        for (var scheme : schemes) {
            boolean wasActive = Objects.equals(scheme.getActive(), 1);
            boolean selected = Objects.equals(scheme.getId(), schemeId);
            if (!wasActive && !selected) continue;
            if (wasActive == selected && Objects.equals(scheme.getLocked(), 1)) continue;
            scheme.setActive(selected ? 1 : 0);
            scheme.setLocked(1);
            scheme.setUpdateTime(now);
            saveHeader(scheme);
        }
        return manager.publishAfterCommit(prepared);
    }

    /** 字段元数据（UI 列驱动）。 */
    public List<Map<String, Object>> fieldMeta() {
        return SkillFieldMeta.listForUi();
    }

    /** 技能名表（skillId → name，来自 String.wz），UI 技能树展示用。 */
    public Map<Integer, String> skillNames() {
        Map<Integer, String> names = new LinkedHashMap<>();
        for (Integer id : SkillFactory.getSkills().keySet()) {
            String name = SkillFactory.getSkillName(id);
            names.put(id, name == null || name.isBlank() ? String.valueOf(id) : name);
        }
        return names;
    }

    /** 技能树元数据（含职业/转数/描述/maxLevel），供前端按「大职业→几转→技能」分层懒加载。 */
    public List<Map<String, Object>> skillTree() {
        List<Map<String, Object>> tree = new ArrayList<>();
        for (Map.Entry<Integer, Skill> sk : SkillFactory.getSkills().entrySet()) {
            int id = sk.getKey();
            String name = SkillFactory.getSkillName(id);
            String desc = SkillFactory.getSkillDesc(id);
            tree.add(SkillTreeClassify.meta(id,
                    name == null || name.isBlank() ? String.valueOf(id) : name,
                    desc, sk.getValue().getMaxLevel()));
        }
        tree.sort(Comparator.comparingInt(m -> (Integer) m.get("id")));
        return tree;
    }

    /**
     * 扫描客户端 Data 根下的技能资源目录（img/wz/nx），供「选目录导入」展示与校验。
     * 仅做文件清单与存在性判断，不裸读/裸拷二进制（WZ/IMG 解析循 orange-wz MCP 门禁，
     * 服务端真正初始化以 SkillFactory 已加载的 WZ 数值镜像为权威）。
     */
    public Map<String, Object> scanSource(String sourceDir) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (sourceDir == null || sourceDir.isBlank()) {
            result.put("ok", false);
            result.put("message", "sourceDir required");
            result.put("files", List.of());
            return result;
        }
        java.nio.file.Path root;
        try {
            root = java.nio.file.Path.of(sourceDir.trim()).toAbsolutePath().normalize();
        } catch (Exception ex) {
            result.put("ok", false);
            result.put("message", "illegal path: " + ex.getMessage());
            result.put("files", List.of());
            return result;
        }
        if (!java.nio.file.Files.isDirectory(root)) {
            result.put("ok", false);
            result.put("message", "not a directory: " + root);
            result.put("files", List.of());
            return result;
        }
        final java.nio.file.Path skillRoot = root.resolve("Skill");
        java.nio.file.Path scanRoot = java.nio.file.Files.isDirectory(skillRoot) ? skillRoot : root;
        List<Map<String, Object>> files = new ArrayList<>();
        try (var stream = java.nio.file.Files.walk(scanRoot, 2)) {
            stream.filter(java.nio.file.Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                        return n.endsWith(".img") || n.endsWith(".wz") || n.endsWith(".nx") || n.endsWith(".xml");
                    })
                    .sorted()
                    .limit(500)
                    .forEach(p -> {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("path", p.toString());
                        item.put("name", p.getFileName().toString());
                        item.put("size", p.toFile().length());
                        files.add(item);
                    });
        } catch (Exception ex) {
            log.warn("[SkillScheme] scan source failed: {}", ex.getMessage());
        }
        result.put("ok", true);
        result.put("resolvedRoot", root.toString());
        result.put("skillRoot", scanRoot.toString());
        result.put("fileCount", files.size());
        result.put("files", files);
        return result;
    }
}
