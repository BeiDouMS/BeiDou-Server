package org.gms.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 启动器补丁本地静态托管与发布配置（gms.launcher.*）。
 * <p>
 * 目录结构：
 * <ul>
 *   <li>{@code <patchRoot>/staging/}：运营/开发者直接覆盖放入待发布的新客户端文件</li>
 *   <li>{@code <patchRoot>/objects/<sha256前2位>/<sha256>}：不可变内容寻址对象池，永不脏读、支持秒级回滚</li>
 *   <li>{@code <patchRoot>/manifests/<channel>-<version>.json}：不可变版本清单</li>
 *   <li>{@code <patchRoot>/base/}：首次安装分卷 .zip 底包目录</li>
 *   <li>{@code <patchRoot>/banners/}：启动器上传的海报/主视觉图片</li>
 * </ul>
 */
@Data
@Component
@ConfigurationProperties(prefix = "gms.launcher")
public class LauncherPatchProperties {
    /** 本地补丁根目录（默认工作目录下 client-patch）。 */
    private String patchRoot = "client-patch";
    /** 对外公开静态前缀。 */
    private String publicPathPrefix = "/public/patch";
    /** 可选 Ed25519 私钥文件路径（PKCS#8 PEM 或 32B/64B Base64 种子，留空则不签名）。 */
    private String ed25519PrivateKeyFile = "";
    /** 发布 .img 前是否启用密钥红线检查（拦截明显损坏或非法魔数文件）。 */
    private boolean verifyImgMagic = true;

    public Path resolveRoot() {
        return Paths.get(patchRoot).toAbsolutePath().normalize();
    }

    public Path ensureSubDir(String sub) throws IOException {
        Path dir = resolveRoot().resolve(sub).normalize();
        Files.createDirectories(dir);
        return dir;
    }

    public void ensureAllDirs() throws IOException {
        ensureSubDir("staging");
        ensureSubDir("objects");
        ensureSubDir("manifests");
        ensureSubDir("base");
        ensureSubDir("banners");
    }
}
