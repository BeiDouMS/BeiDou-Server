/*
This file is part of the OdinMS Maple Story Server
Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
Matthias Butz <matze@odinms.de>
Jan Christian Meyer <vimes@odinms.de>

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as
published by the Free Software Foundation version 3 as published by
the Free Software Foundation. You may not use, modify or distribute
this program under any other version of the GNU Affero General Public
License.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.gms.scripting;

import org.gms.client.Client;
import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.gms.util.I18nUtil;
import org.gms.util.RuntimePaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.oracle.truffle.js.scriptengine.GraalJSEngineFactory;
import org.graalvm.polyglot.Engine;

import javax.script.*;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * @author Matze
 */
public abstract class AbstractScriptManager {
    private static final Logger log = LoggerFactory.getLogger(AbstractScriptManager.class);
    private static final String SCRIPT_DIRECTORY = "scripts";
    // 2026-12-13 NPC 对话提速：强类型 factory 直接取 polyglot Engine。
    // 共享 Engine（GraalVM VM 实例，创建昂贵，设计为线程安全可共享）+ 每脚本
    // 独立 ScriptEngine(Context)，既省冷启动开销，又保持玩家脚本状态隔离不串号。
    // static = 所有子类（NPC/Quest/Portal/Map/Reactor/Event）共用同一个 VM。
    private static final GraalJSEngineFactory SEF = new GraalJSEngineFactory();
    private static final Engine SHARED_ENGINE = SEF.getPolyglotEngine();

    protected AbstractScriptManager() {
    }

    protected Path resolveScriptPath(String path) {
        // 读取当前服务端语言配置，用于拼出 scripts-语言 目录名，例如 scripts-zh-CN。
        ServiceProperty serviceProperty = ServerManager.getApplicationContext().getBean(ServiceProperty.class);

        // 默认脚本目录始终是 scripts，里面保留英文原版脚本。
        Path scriptPath = RuntimePaths.getScriptsHome().resolve(path);
        // 语言脚本目录只放已本地化的脚本文件，不要求复制完整 scripts 目录。
        Path scriptLangPath = RuntimePaths.getScriptsHome(serviceProperty.getLanguage()).resolve(path);

        // 按文件级别选择脚本：先找语言文件，找不到再回退到英文原版文件；
        // 2026-12-24: 最后回退到 ref079/ 隔离命名空间，承载 079MAX4 完整玩法脚本树，
        // 不覆盖任何 BeiDou 原生脚本，保证道具发放/消耗全流程成对不同时缺失。
        Path actualPath;
        Path ref079Path = RuntimePaths.getScriptsHome().resolve("ref079").resolve(path);
        if (Files.exists(scriptLangPath)) {
            actualPath = scriptLangPath;
        } else if (Files.exists(scriptPath)) {
            actualPath = scriptPath;
        } else if (Files.exists(ref079Path)) {
            actualPath = ref079Path;
        } else {
            return null;
        }

        return actualPath;
    }

    protected ScriptEngine getInvocableScriptEngine(String path) {
        Path actualPath = resolveScriptPath(path);
        if (actualPath == null) return null;

        // 2026-12-13 NPC 对话提速：共享 polyglot Engine，每个脚本独立 Context。
        // GraalJSScriptEngine.create(sharedEngine, null) 复用同一个 VM，
        // 省掉每次 new ScriptEngine 时重建 polyglot Engine 的几百 ms~1s 冷启动。
        // Context 仍独立，cm 由调用方 put 进各自引擎，跨玩家状态互不污染。
        ScriptEngine engine = GraalJSScriptEngine.create(SHARED_ENGINE, null);
        enableScriptHostAccess((GraalJSScriptEngine) engine);

        // 用 UTF-8 读取并执行脚本；执行失败时返回 null，让调用方按原逻辑处理缺失脚本。
        try (BufferedReader br = Files.newBufferedReader(actualPath, StandardCharsets.UTF_8)) {
            engine.eval(br);
        } catch (final ScriptException | IOException t) {
            log.warn(I18nUtil.getLogMessage("AbstractScriptManager.getInvocableScriptEngine.warn1"), path, t);
            return null;
        }

        return (GraalJSScriptEngine) engine;
    }

    protected ScriptEngine getInvocableScriptEngine(String path, Client c) {
        // 缓存键统一使用默认脚本前缀加相对路径，避免读取和写入缓存时使用不同 key。
        String scriptKey = SCRIPT_DIRECTORY + "/" + path;
        ScriptEngine engine = c.getScriptEngine(scriptKey);
        if (engine == null) {
            // 客户端当前没有缓存时，再按文件级 i18n 规则加载脚本。
            engine = getInvocableScriptEngine(path);
            // 2026-12-06: 脚本文件不存在时engine为null,不缓存(避免setScriptEngine put null NPE)。
            if (engine != null)
                c.setScriptEngine(scriptKey, engine);
        }

        return engine;
    }

    /**
     * 允许脚本通过 Java.type() 查找并调用服务端 Java 类。
     */
    private void enableScriptHostAccess(GraalJSScriptEngine engine) {
        // GraalJS 的 host 访问开关需要写入引擎作用域绑定。
        Bindings bindings = engine.getBindings(ScriptContext.ENGINE_SCOPE);
        bindings.put("polyglot.js.allowHostAccess", true);
        bindings.put("polyglot.js.allowHostClassLookup", true);
    }

    protected void resetContext(String path, Client c) {
        // 重置时使用同一个缓存 key，确保能清掉上面 setScriptEngine 写入的脚本引擎。
        c.removeScriptEngine(SCRIPT_DIRECTORY + "/" + path);
        // 2026-12-24: 若实际命中 ref079 回退，清缓存时也要清对应 key。
        c.removeScriptEngine(SCRIPT_DIRECTORY + "/ref079/" + path);
    }
}
