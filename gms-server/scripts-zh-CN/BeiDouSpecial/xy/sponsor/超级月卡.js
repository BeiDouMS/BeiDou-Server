/*
 * 超级月卡 <超划算，必买>：借 20dalu 超值月卡.js 原型（188赞助/30日 + 每日领工资）
 * 扣可消费赞助办理，写角色扩展值记录到期，每日事务领取一次工资
 */
var CARD_KEY = "super_monthcard_expire";
var viewedExpire = "";
function start() { status = -1; action(1, 0, 0); }
function action(mode, type, selection) {
    if (mode == -1) { cm.dispose(); return; }
    if (mode == 0 && status == 0) { cm.dispose(); return; }
    if (mode == 1) status++; else status--;
    if (status == 0) {
        var expire = cm.getCharacterExtendValue(CARD_KEY);
        viewedExpire = expire == null ? "" : String(expire);
        var now = java.lang.System.currentTimeMillis();
        var active = expire && Number(expire) > now;
        var text = "\t\t#e#d< 超级月卡 >#k#n\r\n\r\n";
        text += "#r超划算，必买！#k 办理后30天内每日可领月卡工资。\r\n\r\n";
        text += "当前状态：" + (active ? "#b有效（至 " + new java.util.Date(Number(expire)).toLocaleString() + "）#k" : "#r未开通#k") + "\r\n\r\n";
        text += "#L0#办理超级月卡（188可消费赞助/30天）#l\r\n";
        text += "#L1#领取今日月卡工资#l\r\n";
        cm.sendSimple(text);
    } else if (status == 1) {
        if (selection == 0) {
            var ServerManager = Java.type('org.gms.manager.ServerManager');
            var membership = ServerManager.getApplicationContext().getBean("commerceMembership");
            var player = cm.getPlayer();
            if (!membership.purchase(player.getAccountId(), player.getId(), viewedExpire)) {
                cm.sendOk("可消费赞助不足188或月卡有效期已变更，请重新打开菜单核对。");
                cm.dispose(); return;
            }
            cm.sendOk("办理成功！超级月卡有效期30天，每日可领工资。");
        } else if (selection == 1) {
            var ServerManager = Java.type('org.gms.manager.ServerManager');
            var rewards = ServerManager.getApplicationContext().getBean("commerceDailyReward");
            var outcome = String(rewards.claim(cm.getPlayer()));
            if (outcome == "GRANTED") {
                cm.sendOk("领取今日月卡工资：点券10000，金币200万！");
            } else if (outcome == "CLAIMED") {
                cm.sendOk("今日工资已领取。");
            } else if (outcome == "EXPIRED") {
                cm.sendOk("尚未开通超级月卡或已过期。");
            } else {
                cm.sendOk("当前无法确认领取结果，请检查余额与月卡状态，稍后重新打开菜单核对。");
            }
        }
        cm.dispose();
    }
}
