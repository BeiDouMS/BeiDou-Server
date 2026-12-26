package org.gms.client;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PathfinderGuideTest {
    // 真正运行转职脚本，只提供本测试允许的 NPC API。若读写 V/HEXA 服务或改旧技能会直接报错。
    private static Object run(String scenario) throws Exception {
        Path script = Path.of("scripts-zh-CN", "BeiDouSpecial", "快速转职.js");
        if (!Files.isRegularFile(script)) script = Path.of("gms-server").resolve(script);
        try (var js = GraalJSScriptEngine.create()) {
            return js.eval("""
                    (function(Java) {
                        var id = 332, lv = 260, message = "", advances = 0;
                        var cm = {
                            getJobId: function() { return id; },
                            getPlayer: function() { return this; },
                            getLevel: function() { return lv; },
                            nextPathfinderJob: function() { return id == 331 ? 332 : 0; },
                            nextPathfinderLevel: function() { return 120; },
                            nextCannoneerJob: function() { return 0; },
                            advancePathfinder: function(to) {
                                if (id != 331 || to != 332 || lv < 120) throw Error("unexpected change");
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
        assertEquals("Pathfinder.advance.level", run("id = 331; lv = 119; start(); return message;"));
        assertEquals("prompt", run("id = 331; lv = 120; start(); return message;"));
        assertEquals("332:1", run("""
                id = 331; lv = 120; start(); action(1, 1, 0); action(1, 1, 0);
                return id + ":" + advances;
                """));
    }

    @Test
    void noEarlyMenuStaleChoicesOrDirectGrantsEvenAtLevel260() throws Exception {
        assertEquals("Pathfinder.advance.fourth", run("start(); return message;"));
        assertEquals(true, run("""
                for (var n = 333; n <= 334; n++) {
                    status = 1; offeredJob = 332; choices = [333, 334];
                    action(1, 4, n);
                    if (status != 99 || message != "") return false;
                }
                if (grantFifthJobSkills(332) || grantSixthJobSkills(332)) return false;
                if (grantFifthJobSkills(532) || grantSixthJobSkills(532)) return false;
                id = 532;
                return grantFifthJobSkills(332) == 0 && grantSixthJobSkills(332) == 0;
                """));
    }

    @Test
    void existingArcherRouteIsUnaffected() throws Exception {
        assertEquals(true, run("""
                id = 300; start(); action(1, 0, 0);
                return message.indexOf("#L310#") >= 0 && message.indexOf("#L320#") >= 0;
                """));
    }
}
