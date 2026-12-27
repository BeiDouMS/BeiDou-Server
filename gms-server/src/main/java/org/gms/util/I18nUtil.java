package org.gms.util;

import org.gms.constants.string.CharsetConstants;
import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.MessageSource;
import org.springframework.context.MessageSourceResolvable;

import java.util.Arrays;
import java.util.Locale;

/**
 * messageSource.getMessage底层是通过循环遍历文件名去读取的
 * 所以将不同文件名定义不同的bean，这样扫描的时候可以少扫描其他文件，直接找到想要对应的文件，节约时间
 */
public class I18nUtil {
    private static <T> T getBeanOrNull(String name, Class<T> type) {
        org.springframework.context.ApplicationContext ctx = ServerManager.getApplicationContext();
        if (ctx == null || ctx instanceof ConfigurableApplicationContext app && !app.isActive()) {
            return null;
        }
        try {
            return name == null ? ctx.getBean(type) : ctx.getBean(name, type);
        } catch (org.springframework.beans.factory.NoSuchBeanDefinitionException e) {
            return null;
        }
    }

    private static Locale serviceLanguage() {
        ServiceProperty property = getBeanOrNull(null, ServiceProperty.class);
        String language = property == null ? null : property.getLanguage();
        return language == null || language.isBlank() ? Locale.SIMPLIFIED_CHINESE : Locale.forLanguageTag(language);
    }

    public static final Locale LANGUAGE = serviceLanguage();
    public static final MessageSource messageSource = new ContextMessageSource("messageSource", new FallbackMessageSource());
    public static final MessageSource logSource = new ContextMessageSource("logSource", messageSource);
    public static final MessageSource exceptionSource = new ContextMessageSource("exceptionSource", messageSource);

    /** 首次调用可能早于 Spring 启动。仅保留转发器，避免离线回退或上一次的 Bean 跨上下文生效。 */
    private record ContextMessageSource(String name, MessageSource fallback) implements MessageSource {
        private MessageSource current() {
            MessageSource source = getBeanOrNull(name, MessageSource.class);
            return source != null && source != this ? source : fallback;
        }

        @Override
        public String getMessage(String code, Object[] args, String defaultMessage, Locale locale) {
            return current().getMessage(code, args, defaultMessage, locale);
        }

        @Override
        public String getMessage(String code, Object[] args, Locale locale) {
            return current().getMessage(code, args, locale);
        }

        @Override
        public String getMessage(MessageSourceResolvable resolvable, Locale locale) {
            return current().getMessage(resolvable, locale);
        }
    }

    /** 无上下文时的最小降级：按消息 key 原样返回，不阻断纯算法链路。 */
    private static final class FallbackMessageSource implements MessageSource {
        @Override
        public String getMessage(String code, Object[] args, String defaultMessage, Locale locale) {
            return defaultMessage != null ? defaultMessage : code;
        }

        @Override
        public String getMessage(String code, Object[] args, Locale locale) {
            return code;
        }

        @Override
        public String getMessage(MessageSourceResolvable resolvable, Locale locale) {
            String[] codes = resolvable.getCodes();
            return codes != null && codes.length > 0 ? codes[0] : resolvable.getDefaultMessage();
        }
    }

    public static String getMessage(String code, Object... args) {
        // 如果当前存在客户端请求，则以客户端的语言为准。如果当前非客户端请求，是服务端主动发给客户端的，则以服务端语言为准
        Locale clientLang = CharsetConstants.getLanguageLocale(ThreadLocalUtil.getClientLang());
        // 确保所有参数转为字符串，包括数字类型（避免千分符问题）
        String[] stringArgs = Arrays.stream(args)
                .map(String::valueOf)
                .toArray(String[]::new);
        return messageSource.getMessage(code, stringArgs, clientLang);
    }

    public static String getMessage(Locale locale, String code, Object... args) {
        return messageSource.getMessage(code, args, locale);
    }

    /**
     * 用StringFormat格式的message，传参是通过{0} {1}
     *
     * @param code messageCode
     * @param args 传参
     * @return 组合后的message
     */
    public static String getLogMessage(String code, Object... args) {
        return logSource.getMessage(code, args, serviceLanguage());
    }

    /**
     * 根据传入的语言获取message
     *
     * @param locale 语言
     * @param code   messageCode
     * @param args   传参
     * @return 组合后的message
     */
    public static String getLogMessage(Locale locale, String code, Object... args) {
        return logSource.getMessage(code, args, locale);
    }

    public static String getExceptionMessage(String code, Object... args) {
        return exceptionSource.getMessage(code, args, serviceLanguage());
    }

    public static String getExceptionMessage(Locale locale, String code, Object... args) {
        return exceptionSource.getMessage(code, args, locale);
    }
}
