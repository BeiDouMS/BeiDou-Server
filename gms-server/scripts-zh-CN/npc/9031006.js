// 仅引导至原报名地图。剧情、钥匙、队伍与次数仍由正式远征核验。
var step=0;
function start() {
    step=1;
    cm.sendSimple("#e匠人街 · 远征向导#n\r\n先在工坊指定追货。请从匠人街出发，到原入口报名。\r\n"+
        "#L1##b阿卡伊勒　140 级　时间神殿入口#k#l\r\n"+
        "#L2##b鲁塔四王　125 级　世界树大厅#k#l\r\n"+
        "#L3##b查询我的前置进度#k#l\r\n"+
        "#L4##b返回工坊选择目标#k#l");
}
function action(mode,type,selection) {
    if (step!==1) return;
    step=0;
    if (mode!==1 || type!==4) { cm.dispose(); return; }
    var p=cm.getPlayer();
    if (selection===4) { cm.dispose(); cm.openNpc(9031000); return; }
    var status=p.getQuestStatus(30027), hasKey=status===1 || status===2;
    if (selection===3) {
        cm.sendOk("古树钥匙任务 30027　"+(hasKey?"已取得资格":"未接取")+
            "\r\n等级达到 125 且完成 30013 后，向 1064004 接取古树钥匙任务。接取或完成的记录均有效，无需重复消耗钥匙。"+
            "\r\n先完成进行中的剧情战，正式远征才计算追货。");
    } else if (p.getMapId()!==910001000 || !p.isAlive() || p.getEventInstance()!=null) {
        cm.sendOk("请先从普通城镇前往匠人街。");
    } else if (selection===1 && p.getLevel()>=140) {
        cm.dispose(); cm.warp(272030300,"sp"); return;
    } else if (selection===2 && p.getLevel()>=125 && hasKey) {
        cm.dispose(); cm.warp(105200000,"sp"); return;
    } else {
        cm.sendOk("请确认等级和原远征前置条件。鲁塔四王需要已接取或完成古树钥匙任务。");
    }
    cm.dispose();
}
