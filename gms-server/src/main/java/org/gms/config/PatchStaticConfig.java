package org.gms.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.util.I18nUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * 启动器与补丁静态资源目录映射（Spring ResourceHttpRequestHandler 原生支持 HTTP Range 断点续传）。
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class PatchStaticConfig implements WebMvcConfigurer {
    private static final CacheControl OBJECTS_CACHE = CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable();
    private static final CacheControl BASE_CACHE = CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic();
    private static final CacheControl MANIFEST_CACHE = CacheControl.noCache().mustRevalidate();

    private final LauncherPatchProperties properties;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        try {
            properties.ensureAllDirs();
        } catch (IOException e) {
            log.warn(I18nUtil.getLogMessage("Launcher.patchDirInitFailed"), e.getMessage());
        }
        Path root = properties.resolveRoot();
        String objectsLoc = root.resolve("objects").toUri().toString();
        String baseLoc = root.resolve("base").toUri().toString();
        String manifestsLoc = root.resolve("manifests").toUri().toString();
        String bannersLoc = root.resolve("banners").toUri().toString();

        registry.addResourceHandler("/public/patch/objects/**")
                .addResourceLocations(objectsLoc)
                .setCacheControl(OBJECTS_CACHE);
        registry.addResourceHandler("/public/patch/base/**")
                .addResourceLocations(baseLoc)
                .setCacheControl(BASE_CACHE);
        registry.addResourceHandler("/public/patch/manifests/**")
                .addResourceLocations(manifestsLoc)
                .setCacheControl(MANIFEST_CACHE);
        registry.addResourceHandler("/public/patch/banners/**")
                .addResourceLocations(bannersLoc)
                .setCacheControl(BASE_CACHE);
    }
}
