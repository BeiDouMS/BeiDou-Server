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

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.PlayerLoggedinDataService;
import org.springframework.stereotype.Service;

import org.gms.client.BuddyList;
import org.gms.client.BuddylistEntry;
import org.gms.client.Character;
import org.gms.server.setitem.SetItemManager;
import org.gms.client.CharacterNameAndId;
import org.gms.client.Client;
import org.gms.client.Disease;
import org.gms.client.Family;
import org.gms.client.FamilyEntry;
import org.gms.client.Mount;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.PetPickupRules;
import org.gms.client.keybind.KeyBinding;
import org.gms.config.GameConfig;
import org.gms.constants.game.GameConstants;
import org.gms.manager.ServerManager;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.net.server.PlayerBuffValueHolder;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.net.server.channel.CharacterIdChannelPair;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.net.server.coordinator.world.EventRecallCoordinator;
import org.gms.net.server.guild.Alliance;
import org.gms.net.server.guild.Guild;
import org.gms.net.server.guild.GuildPackets;
import org.gms.net.server.world.PartyCharacter;
import org.gms.net.server.world.PartyOperation;
import org.gms.net.server.world.World;
import org.gms.server.DailyCheckinRewards;
import org.gms.server.DailyCheckinStore;
import org.gms.server.quest.medal.OutstandingCitizenMedal;
import org.gms.service.HpMpAlertService;
import org.gms.util.I18nUtil;
import org.gms.util.packets.WeddingPackets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.server.life.MobSkill;
import org.gms.service.NoteService;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;
import org.gms.util.ExtendUtil;
import org.gms.constants.string.ExtendType;
import org.gms.client.BuffStat;
import java.util.Collections;

import java.sql.SQLException;
import java.util.*;
import java.util.Map.Entry;

public final class PlayerLoggedinHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(PlayerLoggedinHandler.class);
    private static final Set<Integer> attemptingLoginAccounts = new HashSet<>();

    private final NoteService noteService;

    private static final HpMpAlertService hpMpAlertService = ServerManager.getApplicationContext().getBean(HpMpAlertService.class);

    public PlayerLoggedinHandler(NoteService noteService) {
        this.noteService = noteService;
    }

    private boolean tryAcquireAccount(int accId) {
        synchronized (attemptingLoginAccounts) {
            if (attemptingLoginAccounts.contains(accId)) {
                return false;
            }

            attemptingLoginAccounts.add(accId);
            return true;
        }
    }

    private void releaseAccount(int accId) {
        synchronized (attemptingLoginAccounts) {
            attemptingLoginAccounts.remove(accId);
        }
    }

    @Override
    public final boolean validateState(Client c) {
        return !c.isLoggedIn();
    }

    @Override
    public final void handlePacket(InPacket p, Client c) {  //角色进入频道函数入口
        final int cid = p.readInt(); // TODO: investigate if this is the "client id" supplied in PacketCreator#getServerIP()
        final Server server = Server.getInstance();

        if (!c.tryacquireClient()) {
            // 未取得会话锁时不能继续领取选角凭据，也不能释放另一线程的锁。
            c.sendPacket(PacketCreator.getAfterLoginError(10));
            return;
        }

        try {
            World wserv = server.getWorld(c.getWorld());
            if (wserv == null) {
                c.disconnect(true, false);
                return;
            }

            Channel cserv = wserv.getChannel(c.getChannel());
            if (cserv == null) {
                c.setChannel(1);
                cserv = wserv.getChannel(c.getChannel());

                if (cserv == null) {
                    c.disconnect(true, false);
                    return;
                }
            }

            Character player = wserv.getPlayerStorage().getCharacterById(cid);

            var transition = server.takeCharacterTransition(c, cid, player == null);
            if (transition == null) {
                c.disconnect(true, false);
                return;
            }

            boolean newcomer = false;
            if (player == null) {
                SessionCoordinator.getInstance().clearLoginHost(c, transition.hwid());
                try {
                    player = Character.loadCharFromDB(cid, c, true);
                    newcomer = true;
                } catch (Exception e) {
                    e.printStackTrace();
                }

                if (player == null) { //If you are still getting null here then please just uninstall the game >.>, we dont need you fucking with the logs
                    c.disconnect(true, false);
                    return;
                }
            }
            // 载入过慢时不可认领同账号后来发起的进图请求。
            if (transition.expiresAt() < server.getCurrentTime()
                    || player.getAccountId() != transition.accountId() || player.getId() != cid) {
                c.disconnect(true, false);
                return;
            }
            c.setHwid(transition.hwid());
            c.setPlayer(player);
            c.setAccID(player.getAccountId());

            boolean allowLogin = true;

                /*  is this check really necessary?
                if (state == Client.LOGIN_SERVER_TRANSITION || state == Client.LOGIN_NOTLOGGEDIN) {
                    List<String> charNames = c.loadCharacterNames(c.getWorld());
                    if(!newcomer) {
                        charNames.remove(player.getName());
                    }

                    for (String charName : charNames) {
                        if(wserv.getPlayerStorage().getCharacterByName(charName) != null) {
                            allowLogin = false;
                            break;
                        }
                    }
                }
                */

            int accId = c.getAccID();
            if (tryAcquireAccount(accId)) { // Sync this to prevent wrong login state for double loggedin handling
                try {
                    int state = c.getLoginState();
                    if (state != Client.LOGIN_SERVER_TRANSITION || !allowLogin) {
                        c.setPlayer(null);
                        c.setAccID(0);

                        if (state == Client.LOGIN_LOGGEDIN) {
                            c.disconnect(true, false);
                        } else {
                            c.sendPacket(PacketCreator.getAfterLoginError(7));
                        }

                        return;
                    }
                    c.updateLoginState(Client.LOGIN_LOGGEDIN);
                } finally {
                    releaseAccount(accId);
                }
            } else {
                c.setPlayer(null);
                c.setAccID(0);
                c.sendPacket(PacketCreator.getAfterLoginError(10));
                return;
            }

            if (!newcomer) {
                c.setLanguage(player.getClient().getLanguage());
                c.setCharacterSlots((byte) player.getClient().getCharacterSlots());
                player.newClient(c);
            }

            // 增加参数判断，避免给客户端发未知包导致异常
            if (GameConfig.getServerBoolean("use_server_auto_pot")) {
                byte hpAlert = hpMpAlertService.getHpAlert(player.getId());
                byte mpAlert = hpMpAlertService.getMpAlert(player.getId());
                // 仅同步给本人：该包属于客户端本地设置且不含角色标识，广播给他人可能污染其本地配置。
                // 后续如需扩展系统设置字段，可在该包尾部追加，保持前两个字节为 HP/MP 警报。
                player.sendPacket(PacketCreator.updateClientSettings(hpAlert, mpAlert));
            }
            // 2026-11-21 七彩棱镜中文包：登录下发本人染色列表（0x184 DYE_LIST，指南 §3.7）。
            // best-effort；染色表未建或异常时静默跳过，不影响登录。
            try {
                org.gms.server.coloring.ColoringPrismSync.onLogin(player);
            } catch (Exception ignored) {
                // 染色同步失败不影响登录
            }
            // 2026-11-30 HEXA 矩阵（6 转）：登录预加载 + 主动下发开窗信息（0x0274）。
            // best-effort：V1.11.33__hexa.sql 只落文件未执行，表不存在时 HexaDAO 降级为空，
            // 不影响登录；玩家打开 HEXA 窗也能再靠 type=7 查询拉取。
            try {
                org.gms.service.HexaMatrixService.load(player.getId());
                // 把 Service 缓存同步进 Character 容器（登录时快照，容器不再是死字段）。
                player.getHexaSkills().clear();
                player.getHexaSkills().addAll(org.gms.service.HexaMatrixService.getSkills(player.getId()));
                player.getHexaStats().clear();
                player.getHexaStats().putAll(org.gms.service.HexaMatrixService.getStats(player.getId()));
                HexaMatrixHandler.sendInformation(c);
            } catch (Exception ignored) {
                // HEXA 同步失败不影响登录
            }
            // 2026-12-02 PLAN-ARCANE：神秘/奥术之力 + 神秘徽章 6 槽解锁状态登录预加载。
            // best-effort：V1.11.41__arcane_force_level.sql 由 Flyway 随部署执行，未执行时
            // ArcaneForceDAO 降级为空，缓存维持默认（6 槽锁 + 200 门），不影响登录。
            try {
                org.gms.service.ArcaneForceService.load(player.getId());
            } catch (Exception ignored) {
                // 神秘之力同步失败不影响登录
            }
            // 2026-12-04 核心强化+5：登录预加载 V 核心 + 主动下发 0x3771 VCORE_LIST。
            // 历史断点：本 handler 原本只 load Hexa/Arcane，VCoreService 从不 load、
            // 也不发 listPacket → 客户端 VCoreState.list 恒空、get_skill_level_bonus 恒 0
            // （见 s9-fifthjob-audit-2026-11-26.md:17）。
            // best-effort：表不存在/DB 异常时 VCoreDAO.loadAll(:153) 内部吞异常降级为空，
            // 不影响登录；ensureInitialCores 只对「已学五转主动技但无匹配核心」做幂等补齐。
            try {
                org.gms.service.VCoreService.load(player.getId());
                // 从 Character 已学技能动态提取五转主动技（400011xxx，等级>0），不硬编码 id。
                // 400001xxx 是 197 强化技段（VCore.img connectSkill），不是玩家主动技，排除。
                java.util.Set<Integer> learnedVSkills = new java.util.LinkedHashSet<>();
                for (java.util.Map.Entry<org.gms.client.Skill, org.gms.model.pojo.SkillEntry> e
                        : player.getSkills().entrySet()) {
                    int sid = e.getKey().getId();
                    if (sid >= 400010000 && sid <= 400099999 && e.getValue().skillLevel > 0) {
                        learnedVSkills.add(sid);
                    }
                }
                org.gms.service.VCoreService.ensureInitialCores(player, learnedVSkills);
                c.sendPacket(org.gms.net.server.channel.handlers.VCoreHandler.listPacket(player));
            } catch (Exception ignored) {
                // V 核心同步失败不影响登录
            }
            // 2026-11-29 修复：combatStatProfile 初始为 EMPTY，需显式 refresh 才聚合
            // 套装/潜能/天赋等真实来源。原登录流程只发 0x175 却没 refresh → 下发全 0，
            // 客户端看到伤害/暴击/抗性全空。先 refresh 再发，保证首登/重登属性为真值。
            try {
                player.refreshCombatProfile();
            } catch (Exception ignored) {
            }
            cserv.addPlayer(player);
            wserv.addPlayer(player);
            player.setEnteredChannelWorld();

            List<PlayerBuffValueHolder> buffs = server.getPlayerBuffStorage().getBuffsFromStorage(cid);
            if (buffs != null) {
                List<Pair<Long, PlayerBuffValueHolder>> timedBuffs = getLocalStartTimes(buffs);
                player.silentGiveBuffs(timedBuffs);
            }
            // [TMS282] 被动锻炼技能重登保持：从 extend_value 读回 skillid+剩余时长，
            // 经 giveBuff 下发，客户端按 skillid 显示 UIBuffList 图标。
            try {
                var ev = ExtendUtil.getExtendValue(String.valueOf(cid),
                        ExtendType.CHARACTER_EXTEND.getType(), "training_skill");
                if (ev != null && ev.getExtendValue() != null) {
                    String[] parts = ev.getExtendValue().split(":");
                    int skillid = Integer.parseInt(parts[0]);
                    long remainMs = Long.parseLong(parts[1]);
                    // TODO: 扣除离线时长(需从 DB characters.lastLogoutTime 读取)，先恢复完整时长。
                    if (remainMs > 0) {
                        c.sendPacket(PacketCreator.giveBuff(skillid, (int) remainMs,
                                Collections.singletonList(new Pair<>(BuffStat.WATK, 0))));
                    }
                }
            } catch (Exception ignored) {
                // 重登恢复失败不影响登录主流程
            }
            // [TMS282] 全职业主动技能 buff 重登保持：从 extend_value 读回 "all_buffs"，
            // 每项 "sourceid:usedTime" 用 SkillFactory 重建 StatEffect（level 取角色技能等级），
            // 再经现有 silentGiveBuffs 恢复。重建不出的项（技能/等级/effect 缺失）跳过，不崩登录。
            try {
                var allBuffsEv = ExtendUtil.getExtendValue(String.valueOf(cid),
                        ExtendType.CHARACTER_EXTEND.getType(), "all_buffs");
                if (allBuffsEv != null && allBuffsEv.getExtendValue() != null
                        && !allBuffsEv.getExtendValue().isEmpty()) {
                    List<PlayerBuffValueHolder> rebuilt = new ArrayList<>();
                    for (String entry : allBuffsEv.getExtendValue().split("\\|")) {
                        if (entry.isEmpty()) {
                            continue;
                        }
                        String[] kv = entry.split(":");
                        if (kv.length != 2) {
                            continue;
                        }
                        try {
                            int rawId = Integer.parseInt(kv[0]);
                            int usedTime = Integer.parseInt(kv[1]);
                            // 写入端只存正 skillid；仍取绝对值兜底，兼容历史负号数据。
                            int skillId = Math.abs(rawId);
                            org.gms.client.Skill skill = SkillFactory.getSkill(skillId);
                            if (skill == null) {
                                continue; // SkillFactory 无此技能，跳过
                            }
                            int level = player.getSkillLevel(skillId);
                            if (level <= 0 || level > skill.getMaxLevel()) {
                                continue; // 技能未学/等级越界，跳过
                            }
                            org.gms.server.StatEffect effect = skill.getEffect(level);
                            if (effect == null) {
                                continue; // 无对应等级 effect，跳过
                            }
                            rebuilt.add(new PlayerBuffValueHolder(usedTime, effect));
                        } catch (Exception skipEntry) {
                            // 单项损坏（数字非法等）跳过，不影响其它 buff 与登录主流程
                        }
                    }
                    if (!rebuilt.isEmpty()) {
                        player.silentGiveBuffs(getLocalStartTimes(rebuilt));
                    }
                }
            } catch (Exception ignored) {
                // 重登恢复失败不影响登录主流程
            }

            Map<Disease, Pair<Long, MobSkill>> diseases = server.getPlayerBuffStorage().getDiseasesFromStorage(cid);
            if (diseases != null) {
                player.silentApplyDiseases(diseases);
            }

            // 轮回：先清理 DB 残留的 1005/1021 键位宏，再下发进图包。
            org.gms.reincarnation.ReincarnationSupport.onLogin(player);
            player.refreshCannoneerSkills(false);
            player.refreshPathfinderSkills(false);
            player.refreshMercedesSkills(false);
            player.restoreWornStats();
            c.sendPacket(PacketCreator.getCharInfo(player));    //这里发送登录成功封包
            // 当前角色必须先创建，旧顺序会让登录快照写到切角前的 Player。
            SetItemManager.sendSetBonusPackets(player);
            player.sendCombatPanelStats();
            // 破功值（单段伤害上限）同步：客户端 0x3730 handler 同时写标题与 clamp。
            // 方案 C 后值 = 角色破功值 + 主/副武器突破汇总（computeEffectiveDamageCap）。
            c.sendPacket(PacketCreator.limitBreakSync(player.computeEffectiveDamageCap()));
            c.sendPacket(PacketCreator.damageSkin(player.getDamageSkin()));
            // 2026-12-24 元素属性伤害系统：登录加载左轮状态与装备附魔缓存，下发 0x374E + 0x374B
            try {
                var elementalService = org.gms.combat.element.ElementalEnchantService.getInstance();
                if (elementalService != null) {
                    elementalService.onLogin(player);
                }
            } catch (Exception ignored) {
                // 元素同步失败不影响登录主流程
            }
            // 伤害皮肤 picker 数据：目录（价格）+ 玩家拥有列表。
            org.gms.client.DamageSkinCatalog.loadOrSeed();
            c.sendPacket(PacketCreator.damageSkinCatalog(org.gms.client.DamageSkinCatalog.getAll()));
            c.sendPacket(PacketCreator.damageSkinInventory(player));
            // 侧栏菜单树（0x3743）：DB 权威快照下发，客户端按 revision 热重载。
            try {
                org.gms.service.SideMenuService sideMenuService =
                        org.gms.manager.ServerManager.getApplicationContext()
                                .getBean(org.gms.service.SideMenuService.class);
                if (sideMenuService != null) sideMenuService.sendTo(c);
            } catch (Exception ignore) {
                // 菜单下发失败不影响登录主流程；客户端保留本地缓存。
            }
            // 技改方案：登录下发相对「客户端版本」的技能覆盖表（空包=清覆盖回退 NX）
            org.gms.service.skill.SkillSchemeManager skillSchemeManager =
                    org.gms.manager.ServerManager.getApplicationContext()
                            .getBean(org.gms.service.skill.SkillSchemeManager.class);
            if (skillSchemeManager != null) {
                skillSchemeManager.sendTo(c);
            }
            // 2026-11-29 S2：首次登录按 use_auto_hide_gm 自动隐身；登录后由 !hide/!unhide
            // 命令决定，换频道/跨服重连要保留玩家的主动选择（!unhide 后保持可见）。
            // hidden 是 Character 纯内存字段、换频道重建后丢失，故在切频道前由
            // setSessionTransitionState 存入 Server.gmHiddenOnTransition（按 cid），
            // 这里读取并一次性消费。无记录 = 首次登录 = 沿用 auto_hide 配置。
            Boolean hiddenIntent = server.consumeGmHiddenOnTransition(player.getId());
            if (hiddenIntent != null) {
                // 换频道/跨服重连：恢复玩家命令决定的隐身意图，不看 auto_hide 配置。
                if (player.isHidden() != hiddenIntent.booleanValue()) {
                    player.toggleHide(true);
                }
            } else {
                // 首次登录：按配置自动隐身。
                if (player.isHidden()) {
                    if (!GameConfig.getServerBoolean("use_auto_hide_gm")) {
                        player.toggleHide(true);
                    }
                } else {
                    if (player.isGM() && GameConfig.getServerBoolean("use_auto_hide_gm")) {
                        player.toggleHide(true);    //设置GM角色隐身
                    }
                }
            }
            player.sendKeymap();
            player.sendQuickmap();
            player.sendMacros();
            // 轮回：按装备授予 1021 技能并刷新键位（须在 getCharInfo/键位/宏之后）。
            org.gms.reincarnation.ReincarnationSupport.afterLoginPackets(player);

            // pot bindings being passed through other characters on the account detected thanks to Croosade dev team
            KeyBinding autohpPot = player.getKeymap().get(91);
            player.sendPacket(PacketCreator.sendAutoHpPot(autohpPot != null ? autohpPot.getAction() : 0));

            KeyBinding autompPot = player.getKeymap().get(92);
            player.sendPacket(PacketCreator.sendAutoMpPot(autompPot != null ? autompPot.getAction() : 0));

            PetPickupRules.sendTo(c);
        player.getMap().addPlayer(player);
            player.visitMap(player.getMap());

            BuddyList bl = player.getBuddylist();
            int[] buddyIds = bl.getBuddyIds();
            wserv.loggedOn(player.getName(), player.getId(), c.getChannel(), buddyIds);
            for (CharacterIdChannelPair onlineBuddy : wserv.multiBuddyFind(player.getId(), buddyIds)) {
                BuddylistEntry ble = bl.get(onlineBuddy.getCharacterId());
                ble.setChannel(onlineBuddy.getChannel());
                bl.put(ble);
            }
            c.sendPacket(PacketCreator.updateBuddylist(bl.getBuddies()));

            c.sendPacket(PacketCreator.loadFamily(player));
            if (player.getFamilyId() > 0) {
                Family f = wserv.getFamily(player.getFamilyId());
                if (f != null) {
                    FamilyEntry familyEntry = f.getEntryByID(player.getId());
                    if (familyEntry != null) {
                        familyEntry.setCharacter(player);
                        player.setFamilyEntry(familyEntry);

                        c.sendPacket(PacketCreator.getFamilyInfo(familyEntry));
                        familyEntry.announceToSenior(PacketCreator.sendFamilyLoginNotice(player.getName(), true), true);
                    } else {
                        log.error(I18nUtil.getLogMessage("PlayerLoggedinHandler.error.message1"), player.getName(), f.getID());
                    }
                } else {
                    log.error(I18nUtil.getLogMessage("PlayerLoggedinHandler.error.message2"), player.getName(), player.getFamilyId());
                    c.sendPacket(PacketCreator.getFamilyInfo(null));
                }
            } else {
                c.sendPacket(PacketCreator.getFamilyInfo(null));
            }

            if (player.getGuildId() > 0) {
                Guild playerGuild = server.getGuild(player.getGuildId(), player.getWorld(), player);
                if (playerGuild == null) {
                    player.deleteGuild(player.getGuildId());
                    player.getMGC().setGuildId(0);
                    player.getMGC().setGuildRank(5);
                } else {
                    playerGuild.getMGC(player.getId()).setCharacter(player);
                    player.setMGC(playerGuild.getMGC(player.getId()));
                    server.setGuildMemberOnline(player, true, c.getChannel());
                    c.sendPacket(GuildPackets.showGuildInfo(player));
                    int allianceId = player.getGuild().getAllianceId();
                    if (allianceId > 0) {
                        Alliance newAlliance = server.getAlliance(allianceId);
                        if (newAlliance == null) {
                            newAlliance = Alliance.loadAlliance(allianceId);
                            if (newAlliance != null) {
                                server.addAlliance(allianceId, newAlliance);
                            } else if (Alliance.isAllianceMissing(allianceId)) {
                                player.getGuild().setAllianceId(0);
                            }
                        }
                        if (newAlliance != null) {
                            c.sendPacket(GuildPackets.updateAllianceInfo(newAlliance, c.getWorld()));
                            c.sendPacket(GuildPackets.allianceNotice(newAlliance.getId(), newAlliance.getNotice()));

                            if (newcomer) {
                                server.allianceMessage(allianceId, GuildPackets.allianceMemberOnline(player, true), player.getId(), -1);
                            }
                        }
                    }
                }
            }
            //展示服务信息
            OutstandingCitizenMedal.refreshEligibility(player);
            noteService.show(player);
            //异常地图掉线信息提示
            c.getSysRescue().showMapChangeMessage(player);

            if (player.getParty() != null) {
                PartyCharacter pchar = player.getMPC();

                //Use this in case of enabling party HPbar HUD when logging in, however "you created a party" will appear on chat.
                //c.sendPacket(PacketCreator.partyCreated(pchar));

                pchar.setChannel(c.getChannel());
                pchar.setMapId(player.getMapId());
                pchar.setOnline(true);
                wserv.updateParty(player.getParty().getId(), PartyOperation.LOG_ONOFF, pchar);
                player.updatePartyMemberHP();
            }

            Inventory eqpInv = player.getInventory(InventoryType.EQUIPPED);
            eqpInv.lockInventory();
            try {
                for (Item it : eqpInv.list()) {
                    player.equippedItem((Equip) it);
                }
            } finally {
                eqpInv.unlockInventory();
            }

            c.sendPacket(PacketCreator.updateBuddylist(player.getBuddylist().getBuddies()));

            CharacterNameAndId pendingBuddyRequest = c.getPlayer().getBuddylist().pollPendingRequest();
            if (pendingBuddyRequest != null) {
                c.sendPacket(PacketCreator.requestBuddylistAdd(pendingBuddyRequest.getId(), c.getPlayer().getId(), pendingBuddyRequest.getName()));
            }

            c.sendPacket(PacketCreator.updateGender(player));
            player.checkMessenger();
            c.sendPacket(PacketCreator.enableReport());
            // Ported families such as Zero need not define a legacy fairy blessing.
            var fairyBlessing = SkillFactory.getSkill(10000000 * player.getJobType() + 12);
            if (fairyBlessing != null) {
                player.changeSkillLevel(fairyBlessing, (byte) (player.getLinkedLevel() / 10), 20, -1);
            }
            player.checkBerserk(player.isHidden());

            // A full character load also rebuilds the quest log after changing channels.
            // Only a freshly loaded character needs its server deadlines registered.
            player.syncQuestExpirations(newcomer);
            if (newcomer) {
                for (Pet pet : player.getPets()) {
                    if (pet != null) {
                        wserv.registerPetHunger(player, player.getPetIndex(pet));
                    }
                }

                Mount mount = player.getMapleMount();   // thanks Ari for noticing a scenario where Silver Mane quest couldn't be started
                if (mount.getItemId() != 0) {
                    player.sendPacket(PacketCreator.updateMount(player.getId(), mount, false));
                }

                // 仅首次进世界且有可领奖励时推送，切频道和商城返回不重复弹出。
                if (player.getLevel() >= DailyCheckinRewards.MIN_LEVEL) {
                    DailyCheckinStore.State checkin = DailyCheckinStore.get().get(player.getId());
                    int day = checkin.claimableNow();
                    if (day > 0) {
                        c.sendPacket(PacketCreator.dailyCheckinSnapshot(day, checkin.claimedMask, 0, true));
                    }
                }

                    /*
                    if (!c.hasVotedAlready()){
                        player.sendPacket(PacketCreator.earnTitleMessage("You can vote now! Vote and earn a vote point!"));
                    }
                    */
                if (player.isGM()) {
                    Server.getInstance().broadcastGMMessage(c.getWorld(), PacketCreator.earnTitleMessage((player.gmLevel() < 6 ? "GM " : "Admin ") + player.getName() + " 登录了游戏"));
                } else {
                    if (GameConfig.getServerBoolean("use_login_notification")) {
                        String msg = I18nUtil.getMessage("Character.login.globalNotice", player.getName());
                        Server.getInstance().broadcastMessage(c.getWorld(), PacketCreator.serverNotice(3, c.getChannel(), msg));
                    }
                }
                if (diseases != null) {
                    for (Entry<Disease, Pair<Long, MobSkill>> e : diseases.entrySet()) {
                        final List<Pair<Disease, Integer>> debuff = Collections.singletonList(new Pair<>(e.getKey(), e.getValue().getRight().getX()));
                        c.sendPacket(PacketCreator.giveDebuff(debuff, e.getValue().getRight()));
                    }
                }
            } else {
                if (player.isRidingBattleship()) {
                    player.announceBattleshipHp();
                }
            }

            player.buffExpireTask();
            player.diseaseExpireTask();
            player.skillCooldownTask();
            player.expirationTask();
            player.questExpirationTask();
            if (GameConstants.hasSPTable(player.getJob()) && player.getJob().getId() != 2001) {
                player.createDragon();
            }

            player.commitExcludedItems();
            showDueyNotification(c, player);

            player.resetPlayerRates();
            if (GameConfig.getServerBoolean("use_add_rates_by_level")) {
                player.setPlayerRates();
            }

            player.setWorldRates();
            player.updateCouponRates();

            player.receivePartyMemberHP();

            if (player.getPartnerId() > 0) {
                int partnerId = player.getPartnerId();
                final Character partner = wserv.getPlayerStorage().getCharacterById(partnerId);

                if (partner != null && !partner.isAwayFromWorld()) {
                    player.sendPacket(WeddingPackets.OnNotifyWeddingPartnerTransfer(partnerId, partner.getMapId()));
                    partner.sendPacket(WeddingPackets.OnNotifyWeddingPartnerTransfer(player.getId(), player.getMapId()));
                }
            }

            if (newcomer) {
                EventInstanceManager eim = EventRecallCoordinator.getInstance().recallEventInstance(cid);
                if (eim != null) {
                    eim.registerPlayer(player);
                }
            }

            // Tell the client to use the custom scripts available for the NPCs provided, instead of the WZ entries.
            if (GameConfig.getServerBoolean("use_npcs_scriptable")) {
                // Create a copy to prevent always adding entries to the server's list.
                Map<Integer, String> npcsIds = GameConfig.getServerObject("npcs_scriptable", new HashMap<>());

                // Any npc be specified as the rebirth npc. Allow the npc to use custom scripts explicitly.
                if (GameConfig.getServerBoolean("use_rebirth_system")) {
                    npcsIds.put(GameConfig.getServerInt("rebirth_npc_id"), "Rebirth");
                }

                c.sendPacket(PacketCreator.setNPCScriptable(npcsIds));
            }

            if (newcomer) {
                player.setLoginTime(System.currentTimeMillis());
            }

            // 2026-12-01 金币市场（282 Tms282FieldEntry.onFieldEntry 移植）：进场自动领取待领枫币/点券。
            // 方法内部先判 enabled（默认 false），未配置时零开销 return，零回归。
            org.gms.service.mesomarket.MesoMarketService.onFieldEntry(player);
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            c.releaseClient();
        }
    }

    private static void showDueyNotification(Client c, Character player) {
        try (var store = PlayerLoggedinDataService.open()) {
            {
                StoreRow rs = StoreRow.first(store.showDueyNotificationSelectDueypackages(player.getId()));
                if (rs != null) {
                    {
                        store.showDueyNotificationUpdateDueypackages(player.getId());

                        c.sendPacket(PacketCreator.sendDueyParcelNotification(rs.getInt("Type") == 1));
                    }
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private static List<Pair<Long, PlayerBuffValueHolder>> getLocalStartTimes(List<PlayerBuffValueHolder> lpbvl) {
        List<Pair<Long, PlayerBuffValueHolder>> timedBuffs = new ArrayList<>();
        long curtime = currentServerTime();

        for (PlayerBuffValueHolder pb : lpbvl) {
            timedBuffs.add(new Pair<>(curtime - pb.usedTime, pb));
        }

        timedBuffs.sort((p1, p2) -> p1.getLeft().compareTo(p2.getLeft()));

        return timedBuffs;
    }
}
