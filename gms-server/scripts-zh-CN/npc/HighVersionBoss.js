/*
 * 高版本BOSS测试中心（脚本中心 9900001 子脚本）
 * 2026-12-01 重写：
 *  - 80个boss真实 Lv/HP 取自服务端 wz/Mob.wz/<id>.img.xml（替换原假数据 Lv.0/隐藏）
 *  - 名字用纯文本（#o<id># 依赖客户端 String/Mob.img，本端缺该表会渲染空白）
 *  - 选择后：咖凌传送门口(410007024有据)，其余在当前地图直接刷怪(cm.spawnMonster)
 *  - 2026-12-02 二次修正：去掉sendYesNo二次确认(减少交互状态错乱)；刷怪改用
 *    MapleMap.spawnMonsterOnGroundBelow 自动落地 + x偏移150避免卡玩家/挡NPC；
 *    sendOk后直接dispose收口，真机反馈"刷怪不稳+二次打不开"修复。
 */
var status = 0;

var BOSS = [
    {id: 8880000, name: "梅格耐斯", lv: 190, hp: "2,000,000,000", map: 0},
    {id: 8880001, name: "梅格耐斯的靈魂", lv: 190, hp: "?", map: 0},
    {id: 8880004, name: "貝代洛斯", lv: 150, hp: "250,000,000", map: 0},
    {id: 8880005, name: "貝代洛斯的靈魂", lv: 2, hp: "?", map: 0},
    {id: 8880006, name: "勝利者", lv: 190, hp: "100,000,000", map: 0},
    {id: 8880007, name: "勝利者的靈魂", lv: 1, hp: "?", map: 0},
    {id: 8880008, name: "特雷格洛", lv: 120, hp: "22,000,000", map: 0},
    {id: 8880009, name: "特雷格洛的靈魂", lv: 1, hp: "?", map: 0},
    {id: 8880100, name: "戴米安", lv: 180, hp: "100,000,000", map: 0},
    {id: 8880102, name: "暗影區", lv: 190, hp: "2,000,000,000", map: 0},
    {id: 8880140, name: "夢中的露希妲", lv: 180, hp: "2,100,000,000", map: 0},
    {id: 8880150, name: "露希妲", lv: 200, hp: "99,999,999", map: 0},
    {id: 8880156, name: "最後的音樂盒", lv: 230, hp: "360,000,000", map: 0},
    {id: 8880157, name: "惡夢毒菇菇", lv: 230, hp: "100,000,000", map: 0},
    {id: 8880158, name: "惡夢之花", lv: 230, hp: "32,374,800", map: 0},
    {id: 8880160, name: "惡夢石巨人", lv: 230, hp: "32,374,800", map: 0},
    {id: 8880162, name: "束縛之花", lv: 230, hp: "35,690,625", map: 0},
    {id: 8880165, name: "惡夢蝴蝶", lv: 200, hp: "23,300,000", map: 0},
    {id: 8880166, name: "惡夢花", lv: 1, hp: "32,374,800", map: 0},
    {id: 8880180, name: "惡夢的石巨人", lv: 230, hp: "32,374,800", map: 0},
    {id: 8880190, name: "夢境的露希妲", lv: 230, hp: "?", map: 0},
    {id: 8880197, name: "音樂盒", lv: 230, hp: "360,000,000", map: 0},
    {id: 8880200, name: "卡翁", lv: 150, hp: "2,055,555,555", map: 0},
    {id: 8880201, name: "雨刷", lv: 179, hp: "6,666,400", map: 0},
    {id: 8880202, name: "葛雷博士", lv: 55, hp: "335,000", map: 0},
    {id: 8880300, name: "威爾", lv: 200, hp: "2,100,000,000", map: 0},
    {id: 8880305, name: "注視的眼睛", lv: 200, hp: "500,000,000", map: 0},
    {id: 8880306, name: "深淵的屏障", lv: 250, hp: "2,000,000,000", map: 0},
    {id: 8880310, name: "投射在鏡面上的威爾", lv: 250, hp: "?", map: 0},
    {id: 8880315, name: "暗之執行者", lv: 200, hp: "10,000,000", map: 0},
    {id: 8880321, name: "巨大蜘蛛的腳", lv: 250, hp: "2,000,000,000", map: 0},
    {id: 8880400, name: "真‧希拉的幻影", lv: 200, hp: "2,100,000,000", map: 0},
    {id: 8880401, name: "黑暗之手", lv: 1, hp: "2,000,000,000", map: 0},
    {id: 8880402, name: "黑暗氣息", lv: 250, hp: "2,000,000,000", map: 0},
    {id: 8880403, name: "死靈史烏", lv: 52, hp: "2,100,000,000", map: 0},
    {id: 8880404, name: "死靈戴米安", lv: 330, hp: "2,100,000,000", map: 0},
    {id: 8880405, name: "真‧希拉", lv: 84, hp: "10,000,000", map: 0},
    {id: 8880415, name: "弱化的真‧希拉", lv: 1, hp: "2,100,000,000", map: 0},
    {id: 8880420, name: "慾望的現身", lv: 210, hp: "10,000,000", map: 0},
    {id: 8880500, name: "創造的伊恩", lv: 2, hp: "2,100,000,000", map: 0},
    {id: 8880501, name: "破壞的雅達巴特", lv: 150, hp: "2,100,000,000", map: 0},
    {id: 8880502, name: "黑魔法師", lv: 26, hp: "2,100,000,000", map: 0},
    {id: 8880505, name: "創造與破壞的騎士", lv: 250, hp: "50,000,000", map: 0},
    {id: 8880506, name: "赤紅閃電", lv: 210, hp: "2,000,000,000", map: 0},
    {id: 8880507, name: "慟哭的障壁", lv: 210, hp: "2,000,000,000", map: 0},
    {id: 8880509, name: "卡麥爾", lv: 2, hp: "143,560,800", map: 0},
    {id: 8880513, name: "伊恩的靈魂", lv: 265, hp: "2,000,000,000", map: 0},
    {id: 8880514, name: "雅達巴特的靈魂", lv: 265, hp: "2,000,000,000", map: 0},
    {id: 8880515, name: "黑魔法師的靈魂", lv: 275, hp: "2,000,000,000", map: 0},
    {id: 8880518, name: "創世之卵", lv: 275, hp: "100,000", map: 0},
    {id: 8880600, name: "受選的賽蓮", lv: 1, hp: "2,100,000,000", map: 0},
    {id: 8880605, name: "奈洛塔現身", lv: 120, hp: "1,000,000,000", map: 0},
    {id: 8880606, name: "奈洛塔的力量", lv: 275, hp: "2,100,000,000", map: 0},
    {id: 8880611, name: "火焰屏障", lv: 275, hp: "2,100,000,000", map: 0},
    {id: 8880614, name: "受選的賽蓮的寶箱", lv: 275, hp: "10,000", map: 0},
    {id: 8880700, name: "守護天使綠水靈", lv: 120, hp: "30,000,000", map: 0},
    {id: 8880702, name: "熔岩綠水靈", lv: 250, hp: "2,100,000,000", map: 0},
    {id: 8880704, name: "搗蛋鬼綠水靈", lv: 250, hp: "2,100,000,000", map: 0},
    {id: 8880705, name: "惡魔水靈", lv: 250, hp: "2,100,000,000", map: 0},
    {id: 8880706, name: "金綠水靈", lv: 250, hp: "2,100,000,000", map: 0},
    {id: 8880707, name: "浪漫主義者綠水靈", lv: 250, hp: "2,100,000,000", map: 0},
    {id: 8880708, name: "光環綠水靈", lv: 250, hp: "2,100,000,000", map: 0},
    {id: 8880725, name: "綠水靈的寶箱", lv: 250, hp: "100,000", map: 0},
    {id: 8880800, name: "監視者卡洛斯", lv: 275, hp: "2,100,000,000", map: 0},
    {id: 8880808, name: "監視者卡洛斯的寶箱", lv: 280, hp: "100,000", map: 0},
    {id: 8880810, name: "監視者的爪牙", lv: 280, hp: "2,100,000,000", map: 0},
    {id: 8880820, name: "淪陷的監視者卡洛斯", lv: 200, hp: "2,100,000,000", map: 0},
    {id: 8880830, name: "窮奇", lv: 155, hp: "2,100,000,000", map: 0},
    {id: 8880831, name: "檮杌", lv: 285, hp: "2,100,000,000", map: 0},
    {id: 8880832, name: "混沌", lv: 1, hp: "2,100,000,000", map: 0},
    {id: 8880836, name: "撕裂的春天", lv: 285, hp: "2,100,000,000", map: 0},
    {id: 8880837, name: "咖凌", lv: 1, hp: "2,100,000,000", map: 410007024},
    {id: 8880839, name: "環繞死亡的窮奇", lv: 199, hp: "200,000,000", map: 0},
    {id: 8880840, name: "環繞死亡的檮杌", lv: 199, hp: "200,000,000", map: 0},
    {id: 8880841, name: "環繞死亡的混沌", lv: 199, hp: "200,000,000", map: 0},
    {id: 8880842, name: "暴走的咖凌", lv: 199, hp: "200,000,000", map: 410007024},
    {id: 8880845, name: "再次綻放的和平", lv: 285, hp: "100,000", map: 0},
    {id: 8880850, name: "失去光明的夏天的檮杌", lv: 275, hp: "2,100,000,000", map: 0},
    {id: 8880851, name: "失去色彩的秋天的混沌", lv: 275, hp: "2,100,000,000", map: 0},
    {id: 8880852, name: "殘酷的冬天的咖凌", lv: 275, hp: "2,100,000,000", map: 0},
];

function start() {
    if (!cm.getPlayer().isGM()) { cm.dispose(); return; }
    status = 0;
    selectedIndex = -1;
    showList();
}

function action(mode, type, selection) {
    if (!cm.getPlayer().isGM()) { cm.dispose(); return; }
    // 任意取消 → 直接收口，不残留状态
    if (mode === -1 || mode === 0) { cm.dispose(); return; }
    // sendOk 回调(mode=1)：status 已置2，直接收口，绝不重复刷怪/传送
    if (status === 2) { cm.dispose(); return; }
    if (status === 0) {
        if (!Number.isInteger(selection) || selection < 0 || selection >= BOSS.length) { cm.dispose(); return; }
        var b = BOSS[selection];
        try {
            if (b.map > 0) {
                // 有门口地图：传送（咖凌）
                cm.warp(b.map, "sp");
                status = 2;
                if (Number(cm.getPlayer().getMapId()) === b.map) {
                    cm.sendOk("已传送到【" + b.name + "】门口（地图 " + b.map + "）。");
                } else {
                    cm.sendOk("未到达【" + b.name + "】门口，请检查目标地图 " + b.map + " 和当前副本限制。");
                }
            } else {
                // 门口未取证：在当前地图刷怪。用 MapleMap.spawnMonsterOnGroundBelow 自动落地，
                // x 偏移 +150 避免刷在玩家身上卡位/挡住脚本中心 NPC（2026-12-02 真机反馈修正）。
                var LifeFactory = Java.type("org.gms.server.life.LifeFactory");
                var Point = Java.type("java.awt.Point");
                var map = cm.getPlayer().getMap();
                // Number() 强转：GraalJS 里 Java int + 数字字面量可能变字符串拼接，
                // 显式转 Number 保证是数值（现成脚本 9108000.js 传的都是字面量整数）。
                var px = Number(cm.getPlayer().getPosition().x) + 150;
                var py = Number(cm.getPlayer().getPosition().y);
                // 只加载选中的模板。缓存的菜单值缺失或过期时，以本次出生实例为准。
                var mob = LifeFactory.getMonster(b.id);
                status = 2;
                if (!mob || mob.getMaxHp() <= 0 || !mob.isAlive()) {
                    cm.sendOk("【" + b.name + "】缺少可用的出生血量，未召唤。请核对模板 " + b.id + "。");
                } else {
                    map.spawnMonsterOnGroundBelow(mob, new Point(px, py));
                    var spawned = map.getMonsterByOid(mob.getObjectId());
                    if (spawned && spawned.equals(mob) && spawned.isAlive()) {
                        var hp = Java.type("java.lang.Long").toString(spawned.getMaxHp());
                        cm.sendOk("已在当前地图刷出【" + b.name + "】 Lv." + spawned.getLevel() +
                            " HP:" + String(hp).replace(/\B(?=(\d{3})+(?!\d))/g, ",") + "。");
                    } else {
                        cm.sendOk("未确认【" + b.name + "】在场，请检查地图与召唤条件。");
                    }
                }
            }
        } catch (e) {
            status = 2;
            cm.sendOk("操作失败：" + e + "。若 boss 已在场，请稍后再试。");
        }
    }
    // sendOk 后 mode=1 会再次进 action；此时 status 已非0，直接 dispose 收口
    cm.dispose();
}

var selectedIndex = -1;

function showList() {
    if (!cm.getPlayer().isGM()) { cm.dispose(); return; }
    var text = "#e#r高版本 BOSS 测试#k#n\r\n";
    text += "#b列表为模板参考值，召唤时核对实际血量。标注门口的仅传送#k\r\n\r\n";
    for (var i = 0; i < BOSS.length; i++) {
        var b = BOSS[i];
        var tag = b.map > 0 ? "门口传送" : (b.hp === "?" ? "先核验血量" : "当前地图刷怪");
        text += "#L" + i + "#" + b.name + " Lv." + b.lv + " HP:" + b.hp + " [" + tag + "]#l\r\n";
    }
    cm.sendSimple(text);
}

// 用 selection 保存选择，避免 action 里丢失（GraalJS 每次 invoke 保留脚本变量，但显式存更稳）
function selectIndex(idx) { selectedIndex = idx; }
