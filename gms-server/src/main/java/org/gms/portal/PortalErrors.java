package org.gms.portal;

import org.gms.exception.BizException;
import org.springframework.context.i18n.LocaleContextHolder;

import java.util.Locale;
import java.util.ResourceBundle;

final class PortalErrors {
    private PortalErrors() {}

    static BizException reject(int code, String key) {
        Locale locale = LocaleContextHolder.getLocale().getLanguage().equals("en") ? Locale.US : Locale.CHINA;
        return new BizException(code, ResourceBundle.getBundle("i18n.portal", locale).getString("portal." + key));
    }

    static BizException invalid() {
        return reject(400, "invalid");
    }
}
