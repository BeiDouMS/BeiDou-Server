
/*
半半入口对话
 */

var status = 0;
var expedition;
var expedMembers;
var player;
var em;
const ExpeditionType = Java.type('org.gms.server.expeditions.ExpeditionType');
const exped = ExpeditionType.PIERRE;
var expedName = "皮埃尔";
var expedBoss = expedName;
var expedMap = "午后茶苑";

var list = "你想做什么？#b\r\n\r\n#L1#查看当前远征队成员#l\r\n#L2#开始战斗！#l\r\n#L3#退出远征队#l";

function start() {
    status = 0;
    action(1, 0, 0);
}

function action(mode, type, selection) {

    player = cm.getPlayer();
    expedition = cm.getExpedition(exped);
    em = cm.getEventManager("PIERREBattle");
    if (mode != 1) { cm.dispose(); return; }
    if (em == null || em.getName() != "PIERREBattle") {
        cm.sendOk("该远征暂未开放，请稍后再试。");
        cm.dispose();
        return;
    }
    if (cm.getEventInstance() != null || !player.isAlive() || player.getMapId() != exped.getLobbyMap()) {
        cm.sendOk("请在远征入口集合，复活后再进行操作。");
        cm.dispose();
        return;
    }
    if (!cm.isQuestStarted(30027) && !cm.isQuestCompleted(30027)) {
        cm.sendOk("请先完成鲁塔比斯剧情并接取任务 30027。古树钥匙是永久凭证，遗失后仍认任务记录。");
        cm.dispose();
        return;
    }
    if (status >= 2 && (expedition == null || !expedition.isRegistering() || !expedition.isLeader(player))) {
        cm.sendOk("远征队状态已改变，请重新对话。");
        cm.dispose();
        return;
    }
    if (mode == -1) {
        cm.dispose();
    } else {
        if (mode == 0) {
            cm.dispose();
            return;
        }

        if (status == 0) {
            if (player.getLevel() < exped.getMinLevel() || player.getLevel() > exped.getMaxLevel()) { //Don't fit requirement, thanks Conrad
                cm.sendOk("挑战" + expedBoss + "需要 " + exped.getMinLevel() + " 至 " + exped.getMaxLevel() + " 级。");
                cm.dispose();
            } else if (expedition == null) { //Start an expedition
                var requirement = "人数 " + exped.getMinSize() + " 至 " + exped.getMaxSize()
                    + " 人，等级 " + exped.getMinLevel() + " 至 " + exped.getMaxLevel() + " 级。\r\n";
                requirement += "古树钥匙永久有效，按任务记录认定，不会扣除。\r\n";
                cm.sendSimple("#e#b<远征：" + expedName + ">#k#n\r\n" + requirement
                    + "战斗限时 120 分钟。开战后重进不重复扣次。\r\n#b#L1#组建远征队#l\r\n#L2#稍后再来#l");
                status = 1;
            } else if (expedition.isLeader(player) && expedition.isRegistering()) {
                cm.sendSimple(list);
                status = 2;
            } else if (expedition.isRegistering()) { //If the expedition is registering
                if (expedition.contains(player)) { //If you're in it but it hasn't started, be patient
                    cm.sendOk("你已经注册了这次远征。请等待 #r" + expedition.getLeader().getName() + "#k 开始。");
                    cm.dispose();
                } else { //If you aren't in it, you're going to get added
                    cm.sendOk(expedition.addMember(cm.getPlayer()));
                    cm.dispose();
                }
            } else if (expedition.isInProgress()) { //Only if the expedition is in progress
                if (expedition.contains(player)) { //If you're registered, warp you in
                    var eim = em.getInstance(exped.name() + player.getClient().getChannel());
                    if (eim != null && !eim.isEventDisposed() && !eim.isEventCleared()
                            && eim.getIntProperty("canJoin") == 1 && eim.getTimeLeft() > 0
                            && cm.getEventInstance() == null) {
                        eim.registerPlayer(player);
                    } else {
                        cm.sendOk("你的远征队已经开始对抗" + expedBoss + "的战斗。让我们为这些勇敢的灵魂祈祷。");
                    }

                    cm.dispose();
                } else { //If you're not in by now, tough luck
                    cm.sendOk("另一支探险队已经主动挑战了" + expedBoss + "，让我们为这些勇敢的灵魂祈祷吧。");
                    cm.dispose();
                }
            }
        } else if (status == 1) {
            if (selection == 1) {
                expedition = cm.getExpedition(exped);
                if (expedition != null) {
                    cm.sendOk("有人已经主动成为了远征队的领袖。试着加入他们吧！");
                    cm.dispose();
                    return;
                }

                var res = cm.createExpedition(exped);
                if (res == 0) {
                    cm.sendOk("#r" + expedBoss + " 远征#k 已经创建。\r\n\r\n再次与我交谈，查看当前队伍，或开始战斗！");
                } else if (res > 0) {
                    cm.sendOk("抱歉，您已经达到了此次远征的尝试配额！请另选他日再试……");
                } else {
                    cm.sendOk("在开始远征时发生了意外错误，请稍后重试。");
                }

                cm.dispose();

            } else if (selection == 2) {
                cm.sendOk("当然，并非每个人都能挑战" + expedBoss + "。");
                cm.dispose();

            }
        } else if (status == 2) {
            if (selection == 1) {
                if (expedition == null) {
                    cm.sendOk("无法加载远征。");
                    cm.dispose();
                    return;
                }
                expedMembers = expedition.getMemberList();
                var size = expedMembers.size();
                if (size == 1) {
                    cm.sendOk("你是探险队中唯一的成员。");
                    cm.dispose();
                    return;
                }
                var text = "以下成员组成了你的探险队（点击成员名字可以将其踢出探险队）：\r\n";
                text += "\r\n\t\t1." + expedition.getLeader().getName();
                for (var i = 1; i < size; i++) {
                    text += "\r\n#b#L" + (i + 1) + "#" + (i + 1) + ". " + expedMembers.get(i).getValue() + "#l\n";
                }
                cm.sendSimple(text);
                status = 6;
            } else if (selection == 2) {
                var min = exped.getMinSize();

                var size = expedition.getMemberList().size();
                if (size < min) {
                    cm.sendOk("你的远征队至少需要有" + min + "名玩家注册。");
                    cm.dispose();
                    return;
                }

                cm.sendOk("请全员在入口集合。确认后前往 #b" + expedMap + "#k。");
                status = 4;
            } else if (selection == 3) {
                const PacketCreator = Java.type('org.gms.util.PacketCreator');
                player.getMap().broadcastMessage(PacketCreator.serverNotice(6, expedition.getLeader().getName() + "探险结束了。"));
                cm.endExpedition(expedition);
                cm.sendOk("这次探险已经结束。有时候最好的策略就是逃跑。");
                cm.dispose();

            }
        } else if (status == 4) {
            if (em == null) {
                cm.sendOk("事件无法初始化，请在论坛上报告此问题。");
                cm.dispose();
                return;
            }

            em.setProperty("leader", player.getName());
            em.setProperty("channel", player.getClient().getChannel());
            if (!em.startInstance(expedition)) {
                cm.sendOk("暂时无法开战。请确认战场空闲，所有队员均在本频道入口、满足条件且有剩余次数。");
                cm.dispose();
                return;
            }

            cm.dispose();

        } else if (status == 6) {
            if (selection > 1 && selection <= expedMembers.size()) {
                var banned = expedMembers.get(selection - 1);
                expedition.ban(banned);
                cm.sendOk("你已经从远征中禁止了 " + banned.getValue() + "。");    // getValue, thanks MedicOP (MicroWilly69) for finding this issue
                cm.dispose();
            } else {
                cm.sendSimple(list);
                status = 2;
            }
        }
    }
}