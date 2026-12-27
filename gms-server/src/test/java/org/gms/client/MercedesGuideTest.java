package org.gms.client;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MercedesGuideTest {
    // 真正运行转职脚本，只提供本测试允许的 NPC API。若读写 V/HEXA 服务或改旧技能会直接报错。
    private static Object run(String scenario) throws Exception {
        Path script = Path.of("scripts-zh-CN", "BeiDouSpecial", "快速转职.js");
        if (!Files.isRegularFile(script)) script = Path.of("gms-server").resolve(script);
        try (var js = GraalJSScriptEngine.create()) {
            return js.eval("""
                    (function(Java) {
                        var id = 2312, lv = 260, message = "", advances = 0;
                        var cm = {
                            getJobId: function() { return id; },
                            getPlayer: function() { return this; },
                            getLevel: function() { return lv; },
                            nextPathfinderJob: function() { return 0; },
                    nextMercedesJob: function() { return id == 2311 ? 2312 : id == 2002 ? 2300 : 0; },
                            nextMercedesLevel: function() { return id == 2002 ? 10 : 120; },
                            nextCannoneerJob: function() { return 0; },
                            advanceMercedes: function(to) {
                                if (id != 2311 || to != 2312 || lv < 120) throw Error("unexpected change");
                                ++advances;
                                id = to;
                                return true;
                            },
                            sendNext: function(s) { message = "next"; },
                            sendSimple: function(s) { message = s; },
                            sendOk: function(s) { message = s; },
                            sendYesNo: function(s) { message = "prompt"; },
                            dispose: function() {}
                        };
                    """ + Files.readString(script) + "\n" + scenario + """
                    })({type: function(cls) {
                        if (cls != "org.gms.util.I18nUtil") throw Error("unexpected access " + cls);
                        return {getMessage: function(key) { return key; }};
                    }});
                    """);
        }
    }

    @Test
    void fourthAdvancementStillRequiresLevelAndOnlyRunsOnce() throws Exception {
        assertEquals("Mercedes.advance.level", run("id = 2311; lv = 119; start(); return message;"));
        assertEquals("prompt", run("id = 2311; lv = 120; start(); return message;"));
        assertEquals("2312:1", run("""
                id = 2311; lv = 120; start(); action(1, 1, 0); action(1, 1, 0);
                return id + ":" + advances;
                """));
    }

    @Test
    void noEarlyMenuStaleChoicesOrDirectGrantsEvenAtLevel260() throws Exception {
        assertEquals("Mercedes.advance.fourth", run("start(); return message;"));
        assertEquals(true, run("""
                for (var n = 2313; n <= 2314; n++) {
                    status = 1; offeredJob = 2312; choices = [2313, 2314];
                    action(1, 4, n);
                    if (status != 99 || message != "") return false;
                }
                if (grantFifthJobSkills(2312) || grantSixthJobSkills(2312)) return false;
                if (grantFifthJobSkills(532) || grantSixthJobSkills(532)) return false;
                id = 532;
                return grantFifthJobSkills(2312) == 0 && grantSixthJobSkills(2312) == 0;
                """));
    }

    @Test
    void firstJobUsesItsOwnLevelAndCanBeCancelled() throws Exception {
        assertEquals("Mercedes.advance.level", run("id = 2002; lv = 9; start(); return message;"));
        assertEquals("prompt:0", run("id = 2002; lv = 10; start(); action(0, 1, 0); return message + ':' + advances;"));
    }

    @Test
    void existingArcherRouteIsUnaffected() throws Exception {
        assertEquals(true, run("""
                id = 300; start(); action(1, 0, 0);
                return message.indexOf("#L310#") >= 0 && message.indexOf("#L320#") >= 0;
                """));
    }
}
