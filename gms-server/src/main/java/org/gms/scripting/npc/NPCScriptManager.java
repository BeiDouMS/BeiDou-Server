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
package org.gms.scripting.npc;

import java.util.ArrayList;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.constants.game.NextLevelType;
import org.gms.model.pojo.NextLevelContext;
import org.gms.net.server.Server;
import org.gms.net.server.world.World;
import org.gms.net.server.world.PartyCharacter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.scripting.AbstractScriptManager;
import org.gms.server.ItemInformationProvider.ScriptedItem;
import org.gms.util.PacketCreator;

import javax.script.Invocable;
import javax.script.ScriptEngine;
import javax.script.ScriptException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Matze
 */
public class NPCScriptManager extends AbstractScriptManager {
    private static final Logger log = LoggerFactory.getLogger(NPCScriptManager.class);
    private static final NPCScriptManager instance = new NPCScriptManager();

    private final Map<Client, NPCConversationManager> cms = new HashMap<>();
    private final Map<Client, Invocable> scripts = new HashMap<>();

    public static NPCScriptManager getInstance() {
        return instance;
    }

    public boolean isNpcScriptAvailable(Client c, String fileName) {
        ScriptEngine engine = null;
        if (fileName != null) {
            engine = getInvocableScriptEngine("npc/" + fileName + ".js", c);
        }

        return engine != null;
    }

    public boolean start(Client c, int npc, Character chr) {
        return start(c, npc, -1, chr);
    }

    public boolean start(Client c, int npc, int oid, Character chr) {
        return start(c, npc, oid, null, chr);
    }

    public boolean start(Client c, int npc, String fileName, Character chr) {
        return start(c, npc, -1, fileName, chr);
    }

    public boolean start(Client c, int npc, int oid, String fileName, Character chr) {
        return start(c, npc, oid, fileName, chr, false, "cm", false);
    }

    // Only a map click has a caller that will open a shop or a default dialog.
    public boolean startMapNpc(Client c, int npc, int oid) {
        return start(c, npc, oid, null, null, false, "cm", true);
    }

    public boolean start(Client c, ScriptedItem scriptItem, Character chr) {
        return start(c, scriptItem.getNpc(), -1, scriptItem.getScript(), chr, true, "im", false);
    }

    public void start(String filename, Client c, int npc, List<PartyCharacter> chrs) {
        try {
            final NPCConversationManager cm = new NPCConversationManager(c, npc, chrs, true);
            cm.dispose();
            if (cms.containsKey(c)) {
                return;
            }
            cms.put(c, cm);
            ScriptEngine engine = getInvocableScriptEngine("npc/" + filename + ".js", c);

            if (engine == null) {
                c.getPlayer().dropMessage(1, "NPC " + npc + " is uncoded.");
                cm.dispose();
                return;
            }
            engine.put("cm", cm);

            Invocable invocable = (Invocable) engine;
            scripts.put(c, invocable);
            try {
                invocable.invokeFunction("start", chrs);
            } catch (final NoSuchMethodException nsme) {
                nsme.printStackTrace();
            }

        } catch (final Exception e) {
            log.error("Error starting NPC script: {}", npc, e);
            dispose(c);
        }
    }

    private boolean start(Client c, int npc, int oid, String fileName, Character chr, boolean itemScript, String engineName, boolean mapFallback) {
        try {
            final NPCConversationManager cm = new NPCConversationManager(c, npc, oid, fileName, itemScript);
            if (cms.containsKey(c)) {
                dispose(c);
            }
            if (c.canClickNPC()) {
                cms.put(c, cm);
                ScriptEngine engine = null;
                if (!itemScript) {
                    if (fileName != null) {
                        engine = getInvocableScriptEngine("npc/" + fileName + ".js", c);
                        if (engine == null) {
                            engine = getInvocableScriptEngine("BeiDouSpecial/" + fileName + ".js", c);
                        }
                        // 2026-12-24: 079MAX4 脚本中心移植隔离命名空间，优先级低于 npc/ 与 BeiDouSpecial/。
                        if (engine == null) {
                            engine = getInvocableScriptEngine("special/" + fileName + ".js", c);
                        }
                    }
                    // 2026-12-24: CongMS 数字二级分发器（如 openNpc(3003332,74)、openNpc(9330079,100)），
                    // 文件名形如 <npcid>_<script>.js，落在 ref079/npc/ 中。
                    if (engine == null && fileName != null) {
                        engine = getInvocableScriptEngine("npc/" + npc + "_" + fileName + ".js", c);
                    }
                } else {
                    if (fileName != null) {     // thanks MiLin for drafting NPC-based item scripts
                        engine = getInvocableScriptEngine("item/" + fileName + ".js", c);
                    }
                }
                if (engine == null) {
                    engine = getInvocableScriptEngine("npc/" + npc + ".js", c);
                    cm.resetItemScript();
                }
                if (engine == null && mapFallback) {
                    // No SEND_OK or enableActions before the caller's OPEN_SHOP.
                    dispose(c);
                    return false;
                }

                if (engine == null) {
                    // 2026-12-24: 移植菜单含大量二级分发目标；目标脚本未迁入时给出明确提示，
                    // 避免点击后无提示直接 dispose 表现为「点了没后续」。
                    cm.sendOk("该子功能尚未移植到当前服务端（NPC " + npc
                            + (fileName != null ? " / " + fileName : "") + "）。");
                    dispose(c, true);
                    return false;
                }
                engine.put(engineName, cm);
                // 2026-12-07: 道具脚本(npc/2040030等宠物脚本)走itemScript路径被注入为im，
                // 但这类NPC脚本内部用cm——cm未定义抛ReferenceError。同时注入cm兼容两类脚本。
                if (itemScript && !"cm".equals(engineName))
                    engine.put("cm", cm);

                Invocable iv = (Invocable) engine;
                scripts.put(c, iv);
                c.setClickedNPC();
                try {
                    iv.invokeFunction("start");
                } catch (final NoSuchMethodException nsme) {
                    try {
                        iv.invokeFunction("start", chr);
                    } catch (final NoSuchMethodException nsma) {
                        nsma.printStackTrace();
                    }
                }
            } else {
                // canClickNPC() 失败（双击第二包落在 500ms 冷却内）：对话通常已由第一包
                // 打开，静默吞掉第二包是正确行为。必须保持 return true —— 若改成 false，
                // handler 会把「冷却拒绝」误判为「无脚本」，对有脚本 NPC 误发默认对话。
                // 2026-12-13：不再发 enableActions()——它会让客户端误以为动作被解锁，
                // 与第一包刚打开的对话抢焦点，表现为「双击半天才弹/弹了又关」。
                // 冷却内的重复包统一静默吞掉；对话已开时由 getCM()!=null 分支兜底。
                if (c.getCM() == null) {
                    c.sendPacket(PacketCreator.enableActions());
                }
            }
            return true;
        } catch (Exception e) {
            log.error("Error starting NPC script: {}", npc, e);
            dispose(c, true);

            return false;
        }
    }

    public void action(Client c, byte mode, byte type, int selection) {
        Invocable iv = scripts.get(c);
        if (iv != null) {
            try {
                c.tryacquireClient();
                c.setClickedNPC();
                iv.invokeFunction("action", mode, type, selection);
            } catch (Exception t) {
                if (getCM(c) != null) {
                    log.error("Error performing NPC script action for npc: {}", getCM(c).getNpc(), t);
                }
                dispose(c, true);
            } finally {
                c.releaseClient();
            }
        } else if (getCM(c) != null) {
            // 2026-11-29：默认对话（无脚本引擎，scripts 无条目）的客户端回复走这里。
            // 旧代码 iv==null 时什么都不做 → CM 残留在 cms → handler:72 的
            // c.getCM()!=null 会把后续所有 NPC 对话挡掉。点任意按钮即 dispose 收口。
            dispose(c, true);
        }
    }

    public void nextLevel(Client c, byte mode, byte type, int selection) {
        Invocable iv = scripts.get(c);
        if (iv != null) {
            try {
                c.tryacquireClient();
                c.setClickedNPC();
                NextLevelContext nextLevelContext = c.getCM().getNextLevelContext();
                switch (nextLevelContext.getLevelType()) {
                    case NextLevelType.SEND_SELECT -> {
                        if (mode == 0) {
                            dispose(c, true);
                            return;
                        }
                        iv.invokeFunction("level" + nextLevelContext.getPrefix() + selection);
                    }
                    case NextLevelType.GET_INPUT_NUMBER, NextLevelType.SEND_NEXT_SELECT -> {
                        if (mode == 0) {
                            dispose(c, true);
                            return;
                        }
                        iv.invokeFunction("level" + nextLevelContext.getNextLevel(), selection);
                    }
                    case NextLevelType.GET_INPUT_TEXT -> {
                        if (mode == 0) {
                            dispose(c, true);
                            return;
                        }
                        iv.invokeFunction("level" + nextLevelContext.getNextLevel(), c.getCM().getText());
                    }
                    case NextLevelType.SEND_LAST_NEXT, NextLevelType.SEND_NEXT, NextLevelType.SEND_LAST,
                         NextLevelType.SEND_OK, NextLevelType.SEND_ACCEPT_DECLINE, NextLevelType.SEND_YES_NO -> {
                        // A last page has a previous level only. OK ends the conversation.
                        if (mode == 1 && nextLevelContext.getLevelType() == NextLevelType.SEND_LAST
                                && nextLevelContext.getNextLevel() == null) {
                            dispose(c, true);
                            return;
                        }
                        if (mode == -1) {
                            dispose(c, true);
                            return;
                        }
                        if (mode == 0) {
                            iv.invokeFunction("level" + nextLevelContext.getLastLevel());
                        } else {
                            iv.invokeFunction("level" + nextLevelContext.getNextLevel());
                        }
                    }
                    default -> {
                        log.error("Unsupported level type: {}", nextLevelContext.getLevelType());
                        dispose(c, true);
                    }
                }
            } catch (Exception t) {
                if (getCM(c) != null) {
                    log.error("Error performing NPC script action for npc: {}", getCM(c).getNpc(), t);
                }
                dispose(c, true);
            } finally {
                c.releaseClient();
            }
        }
    }

    public void dispose(NPCConversationManager cm) {
        Client c = cm.getClient();
        c.getPlayer().setCS(false);
        c.getPlayer().setNpcCooldown(System.currentTimeMillis());
        cms.remove(c);
        scripts.remove(c);

        // 2026-12-24: dispose 必须按实际加载的脚本名清引擎缓存，否则二次点击
        // 同一菜单会命中残留 status/context。优先清 fileName，再清 npc 默认。
        String scriptName = cm.getScriptName();
        if (scriptName != null) {
            for (String folder : new String[]{"npc", "BeiDouSpecial", "special", "item"}) {
                resetContext(folder + "/" + scriptName + ".js", c);
            }
        }
        resetContext("npc/" + cm.getNpc() + ".js", c);
        if (cm.isItemScript()) {
            resetContext("item/" + cm.getNpc() + ".js", c);
        }
        // 2026-12-24: ref079 回退与数字二级分发器也需清缓存
        if (scriptName != null) {
            resetContext("npc/" + cm.getNpc() + "_" + scriptName + ".js", c);
        }

        c.getPlayer().flushDelayedUpdateQuests();
    }

    public void dispose(Client c) {
        dispose(c, false);
    }

    public void dispose(Client c, boolean action) {
        NPCConversationManager cm = cms.get(c);
        if (cm != null) {
            dispose(cm);
        }
        if (action) {
            c.sendPacket(PacketCreator.enableActions());
        }
    }

    public NPCConversationManager getCM(Client c) {
        return cms.get(c);
    }

    /**
     * 2026-11-29 无脚本 NPC 快速对话：不创建 GraalJS 引擎、不做脚本文件 IO，
     * 直接复用 LifeFactory.getNPCDefaultTalk 的内存 WZ 字符串，把对话立即发给客户端。
     * 注册 cms 是为了让客户端的后续 reply（NpcTalkMore）能正常 action/dispose，
     * 否则脚本管理器找不到 CM 会把回复当无效包丢弃。
     */
    public void sendDefaultTalk(Client c, int npcId, int oid) {
        NPCConversationManager cm = new NPCConversationManager(c, npcId, oid, null, false);
        cms.put(c, cm);
        c.setClickedNPC();
        c.getPlayer().setNpcCooldown(System.currentTimeMillis());
        cm.sendDefault();
    }

    // 2026-12-05 真热重载：清manager级引用 + 在线玩家Client.engines中的GraalJS引擎。
    // Quest范式只清manager map是假重载——引擎真正缓存在Client.engines第三层。
    public void reloadScripts() {
        scripts.clear();
        cms.clear();
        Server server = Server.getInstance();
        if (server == null) return;
        for (World world : server.getWorlds()) {
            for (Character chr : new ArrayList<>(world.getPlayerStorage().getAllCharacters())) {
                Client c = chr.getClient();
                if (c != null) {
                    c.removeScriptEnginesByPrefix("scripts/npc/");
                    c.removeScriptEnginesByPrefix("scripts/item/");
                    c.removeScriptEnginesByPrefix("scripts/BeiDouSpecial/");
                    c.removeScriptEnginesByPrefix("scripts/special/");
                }
            }
        }
        log.info("[NPC] reloadScripts: cleared scripts/cms + online clients' script engines");
    }
}
