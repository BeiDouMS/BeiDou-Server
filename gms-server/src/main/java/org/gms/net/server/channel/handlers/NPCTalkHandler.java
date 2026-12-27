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
package org.gms.net.server.channel.handlers;

import org.gms.client.Client;
import org.gms.client.processor.npc.DueyProcessor;
import org.gms.config.GameConfig;
import org.gms.constants.id.MapId;
import org.gms.constants.id.NpcId;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.scripting.npc.NPCScriptManager;
import org.gms.server.life.NPC;
import org.gms.server.life.PlayerNPC;
import org.gms.server.maps.MapObject;
import org.gms.util.PacketCreator;

public final class NPCTalkHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(NPCTalkHandler.class);

    @Override
    public void handlePacket(InPacket p, Client c) {
        if (c.getPlayer().getMapId() == MapId.JAIL) {   //监狱地图不可使用脚本
            c.getPlayer().dropMessage(1,I18nUtil.getMessage("ActionHandler.map.message1"));
            c.sendPacket(PacketCreator.enableActions());
            return;
        } else if (!c.getPlayer().isAlive()) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        // 2026-12-13 NPC 对话提速：npcCd 全部由 System.currentTimeMillis() 写入
        // （NPCScriptManager.dispose/sendDefaultTalk、QuestScriptManager），
        // 这里必须读同一个墙上时钟。原用 currentServerTime() = Server.serverCurrentTime
        // （每 update_interval=777ms 才跳一次的量化时钟），与墙钟混用后
        // 500ms 门几乎恒定命中 → enableActions()+return 不开对话，体感 ~2s。
        // Client.canClickNPC():1610 已做过同样的修正，此处补齐同一处遗漏。
        if (System.currentTimeMillis() - c.getPlayer().getNpcCooldown() < GameConfig.getServerInt("block_npc_race_condition")) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        int oid = p.readInt();
        MapObject obj = c.getPlayer().getMap().getMapObject(oid);
        if (obj instanceof NPC npc) {
            if (!npc.visibleTo(c.getPlayer())) {
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            if (GameConfig.getServerBoolean("use_debug") && c.getPlayer().isGM()) {
                c.getPlayer().dropMessage(5, I18nUtil.getMessage("NPCTalkHandler.handlePacket.message1") + npc.getId());
            }

            if (npc.getId() == NpcId.DUEY) {
                DueyProcessor.dueySendTalk(c, false);
            } else {
                // 2026-11-28：对话已开着时收到重复 NPC_TALK（双击的第二包）——
                // 静默忽略，不再 enableActions()。原实现发 enableActions() 会取消
                // 第一包刚开的对话，表现为「双击半天才弹出/打不开」。
                if (c.getCM() != null || c.getQM() != null) {
                    return;
                }

                // 雇佣商店 / 仓库类 NPC（storebank / trunk）由服务端内置逻辑处理，无需脚本
                // 以 NPC id 为主（服务端 Npc.wz 未必带 storebank 标志），WZ 标志为辅
                // 2026-12-17：原每次点击都 log.info 一行（含 getName/hasStoreBank/hasTrunk），
                // 真机实测同步 RollingFile+Console 单行阻塞 ~1.1s，是"双击慢2秒"主因之一。
                // 降为 debug 且仅 GM+use_debug 时打，生产路径零日志、零 WZ 查询。
                if (GameConfig.getServerBoolean("use_debug") && c.getPlayer().isGM()) {
                    log.debug("NPC talk routed: id={} name={} storebank={} trunk={}",
                            npc.getId(), npc.getName(), npc.hasStoreBank(), npc.hasTrunk());
                }
                // 2026-12-18：Fredrick(9030000) 的 storebank=1，旧条件
                // (id==FREDRICK || hasStoreBank()) 会无条件发 0x23 开窗，
                // 导致 9030000.js 的「有寄存物开窗 / 开店中提示 / 无物提示」分流永远走不到。
                // 现在排除 FREDRICK，交给脚本用 hasMerchantItems() 分流（对齐原生 083：
                // 有物才开窗，无物走 UINpcTalk 对话提示）。其它 storebank NPC 行为不变。
                if (npc.getId() != NpcId.FREDRICK && npc.hasStoreBank()) {
                    c.sendPacket(PacketCreator.getFredrick(c.getPlayer()));
                    return;
                }
                if (npc.hasTrunk() || npc.getId() == NpcId.TRUNK) {
                    c.getPlayer().getStorage().sendStorage(c, npc.getId());
                    return;
                }

                // Custom handling to reduce the amount of scripts needed.
                if (npc.getId() >= NpcId.GACHAPON_MIN && npc.getId() <= NpcId.GACHAPON_MAX) {
                    NPCScriptManager.getInstance().start(c, npc.getId(), "gachapon", null);
                } else if (npc.getName().endsWith("Maple TV")) {
                    NPCScriptManager.getInstance().start(c, npc.getId(), "mapleTV", null);
                } else if (GameConfig.getServerBoolean("use_rebirth_system") && npc.getId() == GameConfig.getServerInt("rebirth_npc_id")) {
                    NPCScriptManager.getInstance().start(c, npc.getId(), "rebirth", null);
                } else {
                    boolean hasNpcScript = NPCScriptManager.getInstance().startMapNpc(c, npc.getId(), oid);
                    if (!hasNpcScript) {
                        if (!npc.hasShop()) {
                            // 2026-11-29：无脚本 NPC 不再静默 enableActions()（表现为
                            // 「点了半天没反应」），直接发内存默认对话，瞬间打开。
                            log.info("NPC {} ({}) has no script; sending default talk", npc.getName(), npc.getId());
                            NPCScriptManager.getInstance().sendDefaultTalk(c, npc.getId(), oid);
                            return;
                        } else if (c.getPlayer().getShop() != null) {
                            c.sendPacket(PacketCreator.enableActions());
                            return;
                        }

                        npc.sendShop(c);
                    }
                }
            }
        } else if (obj instanceof PlayerNPC pnpc) {
            NPCScriptManager nsm = NPCScriptManager.getInstance();

            if (pnpc.getScriptId() < NpcId.CUSTOM_DEV && !nsm.isNpcScriptAvailable(c, "" + pnpc.getScriptId())) {
                nsm.start(c, pnpc.getScriptId(), "rank_user", null);
            } else {
                nsm.start(c, pnpc.getScriptId(), null);
            }
        }
    }
}
