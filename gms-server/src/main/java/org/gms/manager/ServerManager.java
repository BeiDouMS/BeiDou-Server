package org.gms.manager;

import lombok.Getter;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.gms.ServerApplication;
import org.gms.constants.net.ServerConstants;
import org.gms.net.server.Server;
import org.gms.server.mobvac.MobVacManager;
import org.gms.util.I18nUtil;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.net.InetAddress;

@Component
@Slf4j
public class ServerManager implements ApplicationContextAware, ApplicationRunner, DisposableBean {
    @Getter
    private static ApplicationContext applicationContext;

    /** 无 Spring 上下文（离线单测/工具）时注入最小 ApplicationContext，供 Character 等静态 bean 取用降级。 */
    public static void setApplicationContextForOffline(ApplicationContext ctx) {
        applicationContext = ctx;
    }

    @Override
    public void setApplicationContext(@NonNull ApplicationContext applicationContext) throws BeansException {
        ServerManager.applicationContext = applicationContext;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        Server.getInstance().init();

        // 2026-12-07 野外 Boss 统一管理：世界/频道就绪后初始化每频道调度（迁移自 AreaBoss*.js）。
        // 迁移开关 use_wild_boss_manager=false 时内部跳过，回退到原脚本机制。
        org.gms.server.wildboss.WildBossManager wildBossManager =
                applicationContext.getBean(org.gms.server.wildboss.WildBossManager.class);
        wildBossManager.init();

        // 2026-11-21 窗口商城（S10 移植）：以 xy_cashshop_* 表为唯一权威，启动加载内存目录。
        // 放在 Server.init() 之后——此时 Spring 上下文与 PlayerStorage 已就绪，
        // CashShopCatalog.load() 内部通过 ServerManager.getApplicationContext() 取 WindowCashShopService。
        org.gms.server.cashshop.CashShopCatalog.load();

        // 2026-11-18 套装系统：以 xy_set_item 表为唯一权威，启动全量加载缓存。
        // 放在 Server.init() 之后——此时世界/频道/PlayerStorage 已就绪，
        // 热更刷新与发包所需的服务端实例均可用。
        org.gms.server.setitem.SetItemManager.reload();

        // 2026-11-18 天气系统：以 weather_* 表为唯一权威，启动全量加载配置快照并灌入
        // WeatherService，随后广播在线玩家。放在 Server.init() 之后，世界/频道/PlayerStorage 已就绪。
        org.gms.server.weather.WeatherConfigManager.reload();

        // 2026-11-21 魔女森林/突破石配置：以 xy_witch_* 三表为唯一权威，启动全量加载缓存。
        // 放在 Server.init() 之后——世界/频道/PlayerStorage 与 Spring 上下文已就绪。
        org.gms.server.witch.WitchConfigManager.reload();
        // 时段轮换：按配置的 cycle_minutes 定期 reload，使生效时段切换自动生效（web 改周期后下次 reload 重建）。
        try {
            org.gms.server.witch.WitchRotationTask.register();
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger(ServerManager.class)
                    .warn("[WitchConfig] rotation timer register failed", e);
        }

        // 2026-11-24 每日签到 / 每日礼物奖励配置：以 xy_daily_*_reward 两表为权威，
        // 启动全量加载缓存。表空/异常时 Manager 自动回退 Java 常量表，未建表也能开服。
        org.gms.server.daily.DailyCheckinConfigManager.reload();
        org.gms.server.daily.DailyGiftConfigManager.reload();

        // 2026-12-26 聚灵磁珠（地图吸怪）：启动加载全局配置/个人规则并注册周期巡检。
        MobVacManager.init();

        SpringDocConfigProperties springDocConfigProperties = applicationContext.getBean(SpringDocConfigProperties.class);
        SwaggerUiConfigProperties swaggerUiConfigProperties = applicationContext.getBean(SwaggerUiConfigProperties.class);
        Environment environment = applicationContext.getBean(Environment.class);
        log.info(I18nUtil.getLogMessage("ServerManager.run.info3"), ServerConstants.BEI_DOU_VERSION, ServerConstants.BEI_DOU_BUILD_TIME);
        if (springDocConfigProperties.getApiDocs().isEnabled() && swaggerUiConfigProperties.isEnabled()) {
            log.info(I18nUtil.getLogMessage("ServerManager.run.info1"), InetAddress.getLocalHost().getHostAddress(), environment.getProperty("server.port"));
        }
        // 判断是否集成前端，集成则提示前端地址
        try(InputStream resource = ServerApplication.class.getClassLoader().getResourceAsStream("static/index.html")) {
            if (resource != null) {
                log.info(I18nUtil.getLogMessage("ServerManager.run.info2"), InetAddress.getLocalHost().getHostAddress(), environment.getProperty("server.port"));
            }
        }
    }

    @Override
    public void destroy() throws Exception {
        try {
            MobVacManager.shutdown();
        } catch (Exception e) {
            log.warn("[MobVac] shutdown failed", e);
        }
        try {
            org.gms.server.wildboss.WildBossManager wildBossManager =
                    applicationContext.getBean(org.gms.server.wildboss.WildBossManager.class);
            wildBossManager.shutdown();
        } catch (Exception e) {
            log.warn("[WildBoss] shutdown failed", e);
        }
        Server.getInstance().shutdownInternal(false);
    }
}
