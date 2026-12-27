// 匠人街 26。只读本角色的收藏，兑换时再次比较余额。
var book = Java.type("org.gms.server.SoulCollection");
var rules = Java.type("org.gms.server.SoulRules");
var types = Java.type("org.gms.client.inventory.InventoryType");
var stage, selected, balance, page;
var pageSize = 7;
function start() {
    page = 0;
    show();
}
function show() {
    stage = 0;
    var p = cm.getPlayer(), list = book.pools(), i;
    var msg = "#e灵魂收藏#n    " + (page + 1) + "/" + Math.ceil(list.size() / pageSize) + "\r\n";
    msg += "双击消耗栏的首领碎片可存入 1 枚。保留实物可用于融合。\r\n每 10 枚同类碎片换 1 枚绑定宝珠，请预留 1 格。\r\n";
    var weapon = p.getInventory(types.EQUIPPED).getItem(-11);
    if (weapon != null && weapon.getSoulEnchanter() > 0) {
        var marble = rules.marble(2590999 + rules.wire(weapon));
        msg += "#b" + (marble == null ? "主武器已开孔" : marble.name()) + "#k    充能 " + p.getSoulCharge() + "/1000\r\n";
        var opt = rules.option(weapon);
        if (opt != null) {
            var labels = {str:"力量",dex:"敏捷",int:"智力",luk:"运气",all:"全属性",watk:"攻击",matk:"魔力",hp:"生命",mp:"魔法值",
                strRate:"力量",dexRate:"敏捷",intRate:"智力",lukRate:"运气",hpRate:"生命",mpRate:"魔法值",damage:"总伤害",
                bossDamage:"首领伤害",ignorePdr:"无视防御",attackPercent:"攻击",magicAttackPercent:"魔力",allStatPercent:"全属性",critRate:"暴击率"};
            var k = String(opt.key());
            msg += "灵魂属性  " + (labels[k] || k) + " +" + opt.value() + (/Rate$|Percent$|damage|bossDamage|ignorePdr/.test(k) ? "%" : "") + "\r\n";
        }
    }
    for (i = page * pageSize; i < Math.min(list.size(), (page+1)*pageSize); i++) {
        var id = list.get(i).fragment(), n = book.count(p, id);
        msg += "#L" + i + "##i" + id + "# #t" + id + "#  " + (n < 0 ? "暂不可用" : n + "/10") + "#l\r\n";
    }
    if (page > 0) msg += "#L100#上一页#l  ";
    if ((page+1)*pageSize < list.size()) msg += "#L101#下一页#l";
    cm.sendSimple(msg);
}
function action(mode, type, selection) {
    if (mode !== 1 || (stage === 0 && type !== 4) || (stage === 1 && type !== 1)) {
        stage = 2;
        cm.dispose();
        return;
    }
    if (stage === 0) {
        var list = book.pools();
        if (selection === 100 && page > 0) { page--; show(); return; }
        if (selection === 101 && (page+1)*pageSize < list.size()) { page++; show(); return; }
        if (selection < page*pageSize || selection >= (page+1)*pageSize || selection >= list.size()) { cm.dispose(); return; }
        var pool = list.get(selection);
        selected = pool.fragment();
        balance = book.count(cm.getPlayer(), selected);
        if (balance < 10) { cm.sendOk("需要同一种碎片 10 枚。双击背包中的碎片即可存入。"); cm.dispose(); return; }
        var choices = "";
        for (var i=0; i<9; i++) {
            var reward = i===8 ? pool.rare() : pool.first()+i;
            choices += "#i" + reward + "# " + rules.marble(reward).name() + "\r\n";
        }
        stage = 1;
        cm.sendYesNo("消耗 10 枚 #t" + selected + "#，随机获得下列 1 枚绑定宝珠。每种概率均为 1/9。\r\n" + choices);
        return;
    }
    if (stage !== 1) { cm.dispose(); return; }
    stage = 2;
    var result = book.redeem(cm.getPlayer(), selected, balance);
    cm.sendOk(result > 0 ? "获得 #i" + result + "# " + rules.marble(result).name() + "。双击宝珠或拖到背包武器上即可装魂。" :
        "未能兑换。请检查余额、背包空格和唯一道具限制。未扣除碎片。");
    cm.dispose();
}
