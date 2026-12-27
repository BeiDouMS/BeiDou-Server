// 工坊属性附魔。脚本只保留当前菜单与服务器签出的单次报价。
var session, view, names, selected, stage, en;

function tr(cn, english) { return en ? english : cn; }
function finish(text) { stage = -1; cm.sendOk(text); cm.dispose(); }
function option(id, text) { return "#L" + id + "##b" + text + "#k#l\r\n"; }
function money(c) {
    return tr("体力 ","Energy ") + c.energy() + tr("  工费(万) ","  Fee (10k) ") + c.fee()
         + tr("  星之石 ","  Stars ") + c.stars() + tr("  远征印 ","  Seals ") + c.seals();
}
function pct(bp) { return bp / 100 + "%"; }
function stats(a) {
    return tr("阶位 ","Tier ") + a.tier() + tr("  属强 ","  Power ") + a.power()
        + tr("  穿透 ","  Pen ") + pct(a.pen()) + "\r\n"
        + tr("追伤 ","Bonus ") + pct(a.bonus()) + tr("  克制加成 ","  Weakness ") + pct(a.weak());
}
function permanent(code) { return (view.permanent() & (1 << (code - 1))) !== 0; }
function start() {
    stage = 0;
    var lang = Java.type("org.gms.util.ThreadLocalUtil").getClientLang();
    en = String(Java.type("org.gms.constants.string.CharsetConstants").getLanguageLocale(lang).getLanguage()) === "en";
    names = en ? ["Neutral","Fire","Ice","Lightning","Poison","Holy","Dark"] : ["无","火","冰","雷","毒","圣","暗"];
    try {
        session = Java.type("org.gms.server.artisan.ArtisanElements").open(cm.getPlayer());
        if (!session) return finish(tr("当前无法使用工坊，请先离开副本并确认角色存活。","Leave the instance and ensure your character is alive."));
        view = session.view();
        home();
    } catch (err) {
        finish(tr("工坊暂不可用，请稍后重试。","The workshop is unavailable. Try again later."));
    }
}
function home() {
    stage = 0;
    var s = view.status(), text = "#e" + tr("属性工坊","Element workshop") + "#n\r\n" + money(view.wallet())
        + "\r\n" + tr("当前 ","Active ") + names[s.getActiveElem()] + tr("  属强 ","  Power ") + s.getEffectivePower()
        + tr("  共鸣 ","  Resonance ") + s.getResonanceCount() + "\r\n"
        + tr("工费来自账号工坊账本，不扣背包金币。","Fees use account workshop credit. No mesos are taken.") + "\r\n";
    for (var i = 1; i <= 6; i++) {
        var label = permanent(i) ? tr("永久解锁","Permanent")
            : (s.getEquippedMask() & (1 << (i - 1))) ? tr("仅穿戴期间生效","While equipped") : tr("尚未解锁","Locked");
        text += option(i, names[i] + "    " + label);
    }
    cm.sendSimple(text + option(7, tr("查看六属性、克制与共鸣","Effects and resonance"))
        + option(8, tr("资源从哪里来","Resource sources"))
        + option(9, tr("返回匠人街工坊","Back to workshop")));
}
function sources() {
    stage = 1;
    var rows = [
        tr("体力每天 04:00 补 300，上限 900。","Energy +300 at 04:00 daily, up to 900."),
        tr("工费每次勤务得 12 万，日限 2 单、周限 10 单。","Duties pay 120k credit. Limit 2/day and 10/week."),
        tr("每日活跃达到 60 自动开周箱，另得 30 万工费，每周至多 5 箱。","At 60 daily activity, earn 300k credit. Up to 5 boxes/week."),
        tr("星之石在本周第 3、6、9 单勤务各得 1 颗。","Duties 3, 6 and 9 each week award one star each."),
        tr("远征印来自后勤合同或定向追货，合计每周 2 个合同名额。","Supply contracts and targeted hunts share two contracts per week."),
        tr("交 60 只狩猎记录换 1 印，不计勤务。入场前锁定追货目标并完成可领 2 印。","Turn in 60 kills for 1 seal instead of duty or clear a preselected target for 2.")
    ];
    cm.sendSimple(rows.join("\r\n") + "\r\n" + option(99, tr("返回","Back")));
}
function explain() {
    var c = Java.type("org.gms.combat.element.ElementalConfig").load();
    var s = view.status();
    var text = tr("按怪物的对应弱点、耐性和免疫结算，技能原生属性优先。左轮激活属性提供追伤。","Skills keep their native element. The active element adds a separate hit.")
        + "\r\n" + tr("弱点 ×","Weak ×") + c.getWeakBaseMult() + tr("  耐性 ×","  Resist ×") + c.getResistBaseMult()
        + tr("  同源加成 ","  Same element ") + pct(Math.round(c.getSameOriginBonus()*10000))
        + "\r\n" + tr("共鸣门槛为同属性 3、6、9 件。满 6 件或穿透达到 ","Resonance tiers at 3, 6 and 9 pieces. With 6+ pieces or penetration ")
        + pct(Math.round(c.getBreakImmunePen()*10000)) + tr(" 即可破免，倍率 ×"," grants immunity pierce at ×") + c.getBreakImmuneMult()
        + tr("。当前穿透 ",". Current penetration ") + pct(s.getEffectivePenBp()) + "\r\n";
    for (var i=1; i<=6; i++) text += names[i] + tr("  件数 ","  Count ") + s.getCountByElem()[i]
        + tr("  属强 ","  Power ") + s.getPowerByElem()[i] + "\r\n";
    stage = 1;
    cm.sendSimple(text + option(99, tr("返回","Back")));
}
function equipment() {
    stage = 1;
    var text = "#e" + names[selected] + "#n   " + tr("同属性增幅至 5 阶，保留现有高值。","Upgrade to tier 5. Higher existing stats are kept.") + "\r\n"
        + tr("仅列已保存的常规穿戴装备，异属性不可覆盖。","Saved normal equipment only. Existing elements cannot be replaced.") + "\r\n";
    var pieces = view.pieces(), count = 0;
    for (var i = 0; i < pieces.size(); i++) {
        var p = pieces.get(i);
        if (p.code() !== 0 && p.code() !== selected) continue;
        text += option(100+i, "#v"+p.item()+"# #t"+p.item()+"#  " + tr("槽 ","Slot ") + (-p.slot())
            + tr("  阶位 ","  Tier ") + p.stats().tier());
        count++;
    }
    if (!count) text += tr("没有适用装备，穿戴后请先保存角色。","No eligible gear. Save after equipping.") + "\r\n";
    cm.sendSimple(text + option(99, tr("返回","Back")));
}
function quote(index) {
    var q = session.preview(selected, index);
    if (!q) return finish(tr("原属性已高于本阶、已满阶或状态改变，不收取无效升阶费用。","At cap, no improvement or changed state. No charge."));
    stage = 2;
    var text = "#e" + names[selected] + "#n  ";
    if (q.item() === 0) text += tr("为本角色永久解锁该属性，脱下装备后仍可切换。","Unlock permanently on this character, even without gear.");
    else text += "#v"+q.item()+"# #t"+q.item()+"#\r\n" + stats(q.before()) + "\r\n#b" + stats(q.after()) + "#k";
    text += "\r\n" + tr("持有  ","Have  ") + money(view.wallet()) + "\r\n#r" + tr("消耗  ","Cost  ") + money(q.price())
        + "#k\r\n" + tr("只扣工坊账本，确定继续吗？","Use workshop resources and proceed?");
    cm.sendYesNo(text);
}
function action(mode,type,selection) {
    if (mode !== 1 || stage < 0) return cm.dispose();
    if (stage === 0) {
        if (selection === 7) return explain();
        if (selection === 8) return sources();
        if (selection === 9) {
            stage = -1;
            cm.dispose();
            return cm.openNpc(9031000, "9031000");
        }
        if (selection < 1 || selection > 6) return cm.dispose();
        selected = selection;
        if (permanent(selected)) return equipment();
        return quote(-1);
    }
    if (stage === 1) {
        if (selection === 99) return home();
        if (selection < 100 || selection >= 100+view.pieces().size() || !selected) return cm.dispose();
        return quote(selection-100);
    }
    if (stage !== 2) return cm.dispose();
    stage = -1;
    var result = String(session.confirm());
    if (result === "OK") return finish(tr("完成，左轮和装备属性已同步。","Done. Element and equipment updated."));
    if (result === "SHORT") return finish(tr("工坊账本资源不足，未扣费。","Insufficient workshop resources. No charge."));
    if (result === "CHANGED") return finish(tr("角色、装备或报价已变化，请重新打开工坊。","Character, equipment or offer changed. Reopen the workshop."));
    if (result === "REFRESH") return finish(tr("已成功入账，重新登录后查看更新。","Saved. Reconnect to refresh."));
    finish(tr("操作未完成，请重新打开工坊检查账本和装备。","Could not complete. Check your workshop and equipment."));
}
