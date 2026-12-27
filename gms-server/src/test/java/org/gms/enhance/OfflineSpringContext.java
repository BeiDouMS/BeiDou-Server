package org.gms.enhance;

import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

/**
 * 离线单测用最小 Spring 上下文：让 I18nUtil / Character 的静态 bean 取用走真实降级分支，
 * 不连 MySQL、不启动 Netty。
 */
final class OfflineSpringContext {
    private static boolean ready;

    private OfflineSpringContext() {
    }

    static synchronized void ensure() {
        if (ready) {
            return;
        }
        GenericApplicationContext ctx = new GenericApplicationContext();
        // WZFiles.getLanguageFile / CharsetConstants 在上下文非空时会取 ServiceProperty；
        // 离线单测固定 zh-CN，缺失的本地化 WZ 自动回退基础目录，不连 MySQL、不启动 Netty。
        ctx.registerBean(ServiceProperty.class, () -> {
            ServiceProperty property = new ServiceProperty();
            property.setLanguage("zh-CN");
            return property;
        });
        ctx.refresh();
        ServerManager.setApplicationContextForOffline(ctx);
        ready = true;
    }

    static ApplicationContext get() {
        ensure();
        return ServerManager.getApplicationContext();
    }
}
