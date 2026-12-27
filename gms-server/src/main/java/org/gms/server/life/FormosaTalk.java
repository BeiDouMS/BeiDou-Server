package org.gms.server.life;

import org.gms.constants.string.CharsetConstants;
import org.gms.util.I18nUtil;
import org.gms.util.ThreadLocalUtil;

/** Resolve unencodable Formosa ambient text before the 083 packet writer. Never replaces scripted dialog. */
final class FormosaTalk {
    private FormosaTalk() {}

    static String resolve(int npc, String original) {
        if (npc < 9330000 || npc > 9330099 || original == null) return original;
        boolean unreadable = original.contains("???") && original.codePoints().noneMatch(Character::isLetterOrDigit);
        if (!unreadable && original.codePoints().noneMatch(
                cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HANGUL)) return original;

        String suffix = switch (npc) {
            case 9330003, 9330004, 9330005, 9330006, 9330008, 9330016, 9330017,
                 9330019, 9330020, 9330021, 9330022, 9330026, 9330027, 9330029, 9330030 ->
                    Integer.toString(npc);
            case 9330028, 9330032 -> "vendor";
            default -> "street";
        };
        String key = "NightMarket.talk." + suffix;
        var lang = CharsetConstants.getLanguageLocale(ThreadLocalUtil.getClientLang());
        String line = I18nUtil.messageSource.getMessage(key, null, "(...)", lang);
        return line == null || line.isBlank() ? "(...)" : line;
    }
}
