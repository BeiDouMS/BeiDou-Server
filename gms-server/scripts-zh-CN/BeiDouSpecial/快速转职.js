/**
 * 名称：快速转职
 * 功能：可快速转职：冒险家、战神、骑士团
 *       双刀与龙神跳转对应的职业 NPC。
 * 作者：Jason
 * 版本：2.1
 * 日期：20260119
 * 修改：添加4转技能等级初始化（修正职业ID）
 */
var status = -1;
var offeredJob = -1;
var pathfinderOffer = 0;
var mercedesOffer = 0;

// 古迹猎人和双弩精灵当前只开放到四转。目录和旧档可能已有 V / HEXA，不能据此提前发放。
function archerAtLimit(jobid) {
    var current = Number(cm.getJobId());
    return Number(jobid) === 332 || current === 332 || Number(jobid) === 2312 || current === 2312;
}
var choices = [];

function openGuide(npc) {
    status = 99;
    cm.dispose();
    cm.openNpc(npc);
}

function start() {
    status = -1;
    choices = [];
    var current = Number(cm.getJobId());
    mercedesOffer = 0;
    if (current === 2002 || current === 2300 || (current >= 2310 && current <= 2312)) {
        var messages = Java.type('org.gms.util.I18nUtil');
        offeredJob = current;
        if (current === 2312) {
            status = 99;
            cm.sendOk(messages.getMessage("Mercedes.advance.fourth"));
            cm.dispose();
            return;
        }
        var target = cm.getPlayer().nextMercedesJob();
        var minimum = cm.getPlayer().nextMercedesLevel();
        if (target <= 0 || cm.getPlayer().getLevel() < minimum) {
            status = 99;
            cm.sendOk(messages.getMessage("Mercedes.advance.level", String(minimum)));
            cm.dispose();
            return;
        }
        mercedesOffer = target;
        cm.sendYesNo(messages.getMessage("Mercedes.advance.confirm", messages.getMessage("job.name." + target))
            + (target == 2300 ? "\r\n" + messages.getMessage("Mercedes.advance.equipment") : ""));
        return;
    }
    if (current === 332) {
        status = 99;
        pathfinderOffer = 0;
        cm.sendOk(Java.type('org.gms.util.I18nUtil').getMessage("Pathfinder.advance.fourth"));
        cm.dispose();
        return;
    }
    // 古迹猎人从 301 起独立，避免新手进入通用弓手分支或用 301 + 1 计算转职目标。
    pathfinderOffer = cm.getPlayer().nextPathfinderJob();
    if (pathfinderOffer > 0) {
        var text = Java.type('org.gms.util.I18nUtil');
        var need = cm.getPlayer().nextPathfinderLevel();
        if (cm.getPlayer().getLevel() < need) {
            cm.sendOk(text.getMessage("Pathfinder.advance.level", String(need)));
            pathfinderOffer = 0;
            cm.dispose();
            return;
        }
        var jobName = text.getMessage("job.name." + pathfinderOffer);
        cm.sendYesNo(text.getMessage("Pathfinder.advance.confirm", jobName)
            + (pathfinderOffer == 301 ? "\r\n" + text.getMessage("Pathfinder.advance.equipment") : ""));
        return;
    }
    offeredJob = cm.getJobId();
    if (cm.getPlayer().nextCannoneerJob() > 0) return openGuide(1090000);
    // 与地图 NPC 共用同一组逐段等级、确认及发装检查，切勿按尾数跳职业。
    if (offeredJob == 2001 || offeredJob == 2200 || (offeredJob >= 2210 && offeredJob <= 2218)) {
        return openGuide(1013000);
    }
    if (offeredJob == 430 || offeredJob == 431) return openGuide(1056000);
    if (offeredJob == 432) return openGuide(2020011);
    if (offeredJob == 433) return openGuide(2081400);
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (archerAtLimit(offeredJob)) {
        mercedesOffer = 0;
        status = 99;
        pathfinderOffer = 0;
        cm.dispose();
        return;
    }
    if (mercedesOffer > 0) {
        var advance = mercedesOffer;
        mercedesOffer = 0;
        status = 99;
        if (mode == 1 && type == 1 && Number(cm.getJobId()) === offeredJob) {
            var completed = cm.getPlayer().advanceMercedes(advance);
            var messages = Java.type('org.gms.util.I18nUtil');
            cm.sendOk(messages.getMessage(completed ? "Mercedes.advance.success" : "Mercedes.advance.retry"));
        }
        cm.dispose();
        return;
    }
    if (pathfinderOffer > 0) {
        var target = pathfinderOffer;
        pathfinderOffer = 0;
        status = 99;
        if (mode == 1 && type == 1) {
            var ok = cm.getPlayer().advancePathfinder(target);
            var text = Java.type('org.gms.util.I18nUtil');
            cm.sendOk(text.getMessage(ok ? "Pathfinder.advance.success" : "Pathfinder.advance.retry"));
        }
        cm.dispose();
        return;
    }
    if (status >= 2 || mode != 1 || cm.getJobId() != offeredJob ||
            (status <= 0 ? type != 0 : type != 4 || choices.indexOf(Number(selection)) < 0)) {
        status = 99;
        cm.dispose();
    } else {
        status++;
        if (status == 0) {
            cm.sendNext("嗨，我是 #b全职业转职官#k 我可以帮助你快速转职哦~~！");
        } else if (status == 1) {
            var jobid = cm.getJobId();
            var where = "你想转职为一名？\r\n#b";
            if (jobid % 100 == 0) {
                switch (Math.floor(jobid / 100)) {
                    case 0:
                        where += "#L100#战士#l #L200#法师#l #L300#弓箭手#l #L400#飞侠#l #L500#海盗#l #L430#双刀#l\r\n";
                        //where += "#L1100#魂骑士#l #L1200#炎术士#l #L1300#风灵使者#l #L1400#夜行者#l #L1500#奇袭者#l\r\n";
                        //where += "#L2100#战神#l \r\n";
                        break;
                    case 1:
                        where += "#L110#勇士#l #L120#准骑士#l #L130#枪战士#l \r\n";
                        break;
                    case 2:
                        where += "#L210#法师(火,毒)#l #L220#法师(冰,雷)#l #L230#牧师#l \r\n";
                        break;
                    case 3:
                        where += "#L310#猎手#l #L320#弩弓手#l \r\n";
                        break;
                    case 4:
                        where += "#L410#刺客#l #L420#侠客#l \r\n";
                        break;
                    case 5:
                        where += "#L510#拳手#l #L520#火枪手#l \r\n";
                        break;
					case 10:
                        where += "#L1100#魂骑士#l #L1200#炎术士#l #L1300#风灵使者#l #L1400#夜行者#l #L1500#奇袭者#l\r\n";
                        break;
                    case 11:
                        where += "#L1110#魂骑士(二转)#l \r\n";
                        break;
                    case 12:
                        where += "#L1210#炎术士(二转)#l \r\n";
                        break;
                    case 13:
                        where += "#L1310#风灵使者(二转)#l \r\n";
                        break;
                    case 14:
                        where += "#L1410#夜行者(二转)#l \r\n";
                        break;
                    case 15:
                        where += "#L1510#奇袭者(二转)#l \r\n";
                        break;
                    case 20:
                        where += "#L2100#战神#l \r\n";
                        break;
                    case 21:
                        where += "#L2110#战神(二转)#l \r\n";
                        break;
                }
            } else if (jobid % 100 != 0) {
                if (jobid == 532) where += "#L1090000#凯琳：超级技能（140 级起）#l\r\n";
                var stage = jobid == 434 ? 5 : jobid % 10 + 3;
                where += "#L" + (jobid + 1) + "#我要进行#r" + stage + "#k转#l \r\n";
                // 2026-11-30：已学5转V技能则显示6转(HEXA)选项（job不变，用jobid+2做标记）
                if ((jobid % 10 == 2 || jobid == 434) && hasFifthSkills(jobid)) {
                    where += "#L" + (jobid + 2) + "#我要进行#r6#k转(HEXA)#l \r\n";
                }
            }
            // 只有本轮实际显示过的选项才能提交，包括已有五转技能才出现的六转。
            where.replace(/#L(\d+)#/g, function (match, id) {
                choices.push(Number(id));
                return match;
            });
            cm.sendSimple(where);
        } else if (status == 2) {
            if (offeredJob == 532 && selection == 1090000) return openGuide(1090000);
            if (offeredJob == 0 && selection == 430) return openGuide(1056000);
            var changeto = selection;
            var jobid = cm.getJobId();
            if (jobid % 1000 == 0) {
                if (cm.getChar().getLevel() >= 8 && changeto == 200 || cm.getPlayer().getLevel() >= 10) {
                    cm.changeJobById(changeto);
                    cm.dropMessage(5,"【转职系统】玩家 [" + cm.getPlayer() + "] 快速一转");
                } else {
                    cm.sendOk("你还没有满足转职条件！");
                }
            } else if (jobid % 100 == 0) {
                if (cm.getChar().getLevel() >= 30 && cm.getJobId() == 200) {
                    cm.changeJobById(changeto);
                } else if (cm.getChar().getLevel() >= 30) {
                    cm.changeJobById(changeto);
                    cm.dropMessage(5,"【转职系统】玩家 [" + cm.getPlayer() + "] 快速二转");
                } else {
                    cm.sendOk("你还没有满足转职条件！");
                }
            } else if (jobid % 10 == 0) {
                if (cm.getChar().getLevel() >= 70) {
                    cm.changeJobById(changeto);
                    cm.dropMessage(5,"【转职系统】玩家 [" + cm.getPlayer() + "] 快速三转");
                } else {
                    cm.sendOk("你还没有满足转职条件！");
                }
            } else if (jobid % 10 == 1) {
                if (jobid / 1000 >= 1 && jobid / 1000 < 2) {
                    cm.sendOk("骑士团共3转 已完成！");
                } else if (cm.getChar().getLevel() >= 120) {
                    cm.changeJobById(changeto);
                    cm.dropMessage(5,"【转职系统】玩家 [" + cm.getPlayer() + "] 快速四转");

                    // 四转后自动初始化职业技能等级（使用四转后的职业ID）
                    initializeFourthJobSkills(changeto);

                } else {
                    cm.sendOk("你还没有满足转职条件！");
                }
            } else if ((jobid % 10 == 2 || jobid == 434) && selection == jobid + 1) {
                // 2026-11-30 五转：不改 job，按职业派发 V技能(4xxxxxxx)初始 1 级。
                // 权威来源：197 Etc.wz/VCore.img.xml CoreData(type=0,job."0"精确匹配)；
                // maxLevel=25(Skill.wz common/maxLevel)。每职业4个专属主动技能。
                if (cm.getChar().getLevel() < 200) {
                    cm.sendOk("五转需要达到 200 级！");
                } else {
                    var granted = grantFifthJobSkills(jobid);
                    if (granted > 0) {
                        cm.sendOk("五转完成！已习得 " + granted + " 个 V 技能（初始 1 级，可在 V 矩阵中升级）。");
                        cm.dropMessage(5, "【五转系统】玩家 [" + cm.getPlayer() + "] 获得 " + granted + " 个 V 技能");
                    } else {
                        cm.sendOk(hasFifthSkills(jobid) ? "已完成五转。现有等级已保留，请在 V 矩阵中继续升级。" : "该职业的 V 技能数据暂未配置。");
                    }
                }
            } else if ((jobid % 10 == 2 || jobid == 434) && selection == jobid + 2 && hasFifthSkills(jobid)) {
                // 2026-11-30 六转：不改 job，按职业派发 HEXA 6转技能(尾号1500)满级。
                if (cm.getChar().getLevel() < 260) {
                    cm.sendOk("六转需要达到 260 级！");
                } else {
                    var granted = grantSixthJobSkills(jobid);
                    if (granted > 0) {
                        cm.sendOk("六转完成！已习得 " + granted + " 个 HEXA 技能（满级）。");
                        cm.dropMessage(5, "【六转系统】玩家 [" + cm.getPlayer() + "] 获得 " + granted + " 个 HEXA 技能");
                    } else {
                        cm.sendOk("该职业的 HEXA 技能数据暂未配置。");
                    }
                }
            } else {
                cm.sendOk("所有转职已经完成！");
            }
            cm.dispose();
        }
    }
}

// 初始化四转职业技能（等级0，最高10级）
function initializeFourthJobSkills(jobId) {
    var player = cm.getPlayer();
    var skills = [];
    
    // 根据四转职业ID获取对应的技能列表
    switch (jobId) {
        // 战士系列 - 四转
        case 112: // 英雄
            skills = [1121000, 1121001, 1121002, 1121003, 1121004, 1121005, 1121006, 1121008, 1121010];
            break;
        case 122: // 圣骑士
            skills = [1221000, 1221001, 1221002, 1221003, 1221004, 1221005, 1221006, 1221007, 1221009, 1221011];
            break;
        case 132: // 黑骑士
            skills = [1321000, 1321001, 1321002, 1321003, 1321004, 1321005, 1321006, 1321007, 1321009];
            break;
        
        // 法师系列 - 四转
        case 212: // 火毒魔导师
            skills = [2121000, 2121001, 2121002, 2121003, 2121004, 2121005, 2121006, 2121007, 2121008];
            break;
        case 222: // 冰雷魔导师
            skills = [2221000, 2221001, 2221002, 2221003, 2221004, 2221005, 2221006, 2221007, 2221008];
            break;
        case 232: // 主教
            skills = [2321000, 2321001, 2321002, 2321003, 2321004, 2321005, 2321006, 2321007, 2321008, 2321009];
            break;
        
        // 弓箭手系列 - 四转
        case 312: // 神射手
            skills = [3121000, 3121002, 3121003, 3121004, 3121005, 3121006, 3121007, 3121008];
            break;
        case 322: // 箭神
            skills = [3221000, 3221001, 3221002, 3221003, 3221004, 3221005, 3221006, 3221007];
            break;
        
        // 飞侠系列 - 四转
        case 412: // 隐士
            skills = [4121000, 4121001, 4121002, 4121003, 4121004, 4121005, 4121006, 4121007, 4121008, 4121009];
            break;
        case 422: // 侠盗
            skills = [4221000, 4221001, 4221002, 4221003, 4221004, 4221005, 4221006, 4221007, 4221008];
            break;
        
        // 海盗系列 - 四转
        case 512: // 冲锋队长
            skills = [5121000, 5121001, 5121002, 5121003, 5121004, 5121005, 5121006, 5121007, 5121008, 5121009];
            break;
        case 522: // 船长
            skills = [5221000, 5221001, 5221002, 5221003, 5221004, 5221005, 5221006, 5221007, 5221008, 5221009, 5221010];
            break;
        
        // 骑士团系列 - 四转
        case 1112: // 魂骑士（四转）
            skills = [11121000, 11121001, 11121002, 11121003, 11121004];
            break;
        case 1212: // 炎术士（四转）
            skills = [12121000, 12121001, 12121002, 12121003, 12121004];
            break;
        case 1312: // 风灵使者（四转）
            skills = [13121000, 13121001, 13121002, 13121003, 13121004];
            break;
        case 1412: // 夜行者（四转）
            skills = [14121000, 14121001, 14121002, 14121003, 14121004];
            break;
        case 1512: // 奇袭者（四转）
            skills = [15121000, 15121001, 15121002, 15121003, 15121004];
            break;
        
        // 战神系列 - 四转
        case 2112: // 战神（四转）
            skills = [21121000, 21121001, 21121002, 21121003, 21121004];
            break;
        
        default:
            // 尝试自动获取该职业的所有技能
            getAllJobSkills(jobId);
            return;
    }
    
    // 初始化每个技能
    var skillCount = 0;
    for (var i = 0; i < skills.length; i++) {
        if (initializeSkill(skills[i])) {
            skillCount++;
        }
    }
    
    if (skillCount > 0) {
        cm.dropMessage(5, "【技能系统】已初始化 " + skillCount + " 个四转技能，等级0/10");
    } else {
        cm.dropMessage(5, "【技能系统】所有四转技能已初始化或请手动学习");
    }
}

// 初始化单个技能
function initializeSkill(skillId) {
    try {
        var SkillFactory = Java.type('org.gms.client.SkillFactory');
        var skill = SkillFactory.getSkill(skillId);
        
        if (skill == null) {
            return false;
        }
        
        var player = cm.getPlayer();
        
        // 检查玩家是否已有该技能
        var currentLevel = player.getSkillLevel(skill);
        
        // 如果技能等级为0，则设置为0级（可学习）
        if (currentLevel <= 0) {
            // 设置技能等级为0，最高等级为10
            player.changeSkillLevel(skill, 0, 10, -1);
            return true;
        }
        return false;
        
    } catch (e) {
        return false;
    }
}

// 获取职业的所有技能（备用方法）
function getAllJobSkills(jobId) {
    try {
        var player = cm.getPlayer();
        var SkillFactory = Java.type('org.gms.client.SkillFactory');
        
        // 获取该职业的所有技能
        var allSkills = SkillFactory.getAllSkills();
        var skillCount = 0;
        
        // 遍历所有技能，找出属于该职业的四转技能
        for (var i = 0; i < allSkills.size(); i++) {
            var skill = allSkills.get(i);
            var skillJob = skill.getJobId();
            
            // 判断技能是否属于当前职业且是四转技能
            if (skillJob == jobId && skill.isFourthJob()) {
                var currentLevel = player.getSkillLevel(skill);
                if (currentLevel <= 0) {
                    player.changeSkillLevel(skill, 0, 10, -1);
                    skillCount++;
                }
            }
        }
        
        if (skillCount > 0) {
            cm.dropMessage(5, "【技能系统】已初始化 " + skillCount + " 个四转技能，等级0/10");
        }
        
    } catch (e) {
        // 忽略错误
    }
}


// ===== 2026-11-30 五转 V 技能派发表 =====
// 数据源：197 Etc.wz/VCore.img.xml CoreData(type=0, job."0") + Skill.wz common/maxLevel=25
// 每职业 4 个专属主动技能；不改 job id（192 真实机制：5转只送V核心，不动职业）。
var FIFTH_JOB_SKILLS = {
    112: [400011001, 400011027, 400011073, 400011124], // 英雄
    122: [400011003, 400011052, 400011072, 400011131], // 圣骑士
    132: [400011004, 400011054, 400011068, 400011047], // 黑骑士
    212: [400021001, 400021028, 400021066, 400021101], // 火毒魔导师
    222: [400021002, 400021030, 400021067, 400021094], // 冰雷魔导师
    232: [400021003, 400021032, 400021070, 400021086], // 主教
    312: [400031002, 400031020, 400031028, 400031053], // 神射手
    322: [400031006, 400031015, 400031025, 400031055], // 箭神
    412: [400041001, 400041020, 400041038, 400041061], // 隐士
    422: [400041002, 400041025, 400041039, 400041069], // 侠盗
    512: [400051002, 400051015, 400051042, 400051070], // 冲锋队长
    522: [400051006, 400051021, 400051040, 400051073], // 船长
    434: [400041006, 400041021, 400041042, 400041075], // 暗影双刀
    // 2026-12-15 第一批补全：骑士团5职业 + 战神（197 VCore type0 权威，服务端XML REAL + 282资源已验证）
    1112: [400011105, 400011108, 400011109, 400011136], // XY 现有魂骑士资源。VCoreCatalog 同时兼容 282 原映射。
    1212: [400021004, 400021072, 400021092],            // 炎术士（400021042为buff壳无damage，跳过）
    1312: [400031003, 400031022, 400031058],            // 风灵使者（400031030为buff壳，跳过）
    1412: [400041008, 400041037, 400041059],            // 夜行者（400041028为buff壳，跳过）
    1512: [400051007, 400051016, 400051044, 400051058], // 奇袭者
    2112: [400011031, 400011121]                        // 战神（400001024/400010070/400011016服务端无数值/无资源，跳过）
};

function grantFifthJobSkills(jobid) {
    if (archerAtLimit(jobid)) return 0;
    var list = FIFTH_JOB_SKILLS[jobid];
    if (!list) {
        return 0;
    }
    var SkillFactory = Java.type('org.gms.client.SkillFactory');
    var player = cm.getPlayer();
    var count = 0;
    for (var i = 0; i < list.length; i++) {
        try {
            var skill = SkillFactory.getSkill(list[i]);
            if (skill == null) {
                continue;
            }
            // 保留已学技能和模板上限，未学技能从 1 级开始。
            if (player.getSkillLevel(skill) > 0 || skill.getMaxLevel() <= 0) continue;
            player.changeSkillLevel(skill, 1, Math.min(30, skill.getMaxLevel()), -1);
            count++;
        } catch (e) {
            cm.dropMessage(5, "【五转系统】技能 " + list[i] + " 赋予失败: " + e);
        }
    }
    return count;
}


// ===== 2026-11-30 六转 HEXA 技能派发表 =====
// 数据源：TMS282.5 Etc/HexaCore.img + hexa-connect-skills.tsv（core_id 100000xx → connectSkill）
// 6转技能id：H1 = 职业前3位 + "1500"（如英雄112 → 1141500 圣剑降临），
// H2 = TMS282 hexa-connect-skills.tsv:55-69 不规则尾号（不是简单 +3！），
// 数据源 Etc/HexaCore.img connectSkill + wz282/Skill.wz/Skill/*.img.xml。
// 例：英雄 H2=1141502(6thSilentCleave)、圣骑 1241504、黑骑 1341502。
// maxLevel=30。简化版：不改 job，直接 changeSkillLevel 满级。
var SIXTH_JOB_SKILLS = {
    112: [1141500, 1141502], 122: [1241500, 1241504], 132: [1341500, 1341502],
    212: [2141500, 2141504], 222: [2241500, 2241505], 232: [2341500, 2341507],
    312: [3141500, 3141503], 322: [3241500, 3241502], 332: [3341500, 3341505],
    412: [4141500, 4141503], 422: [4241500, 4241503], 434: [4361500, 4361504],
    512: [5141500, 5141507], 522: [5241500, 5241503], 532: [5341500, 5341502],
    // 2026-12-15 第一批补全：骑士团+战神6转H1为8位ID体系（282 _Canvas 资源+服务端XML REAL）
    // H2（尾号1503等）服务端无damage数值，按禁臆造暂不赋予，只给H1。
    1112: [11141500], 1212: [12141500], 1312: [13141500],
    1412: [14141500], 1512: [15141500], 2112: [21141500]
};

function hasFifthSkills(jobid) {
    // 2026-12-04 火炮532：本端197无V技能权威表(FIFTH_JOB_SKILLS无532键)，
    // 改以已学六转H1=5341500(hexa-connect-skills.tsv:18 core10000014 + 534.img.xml:44真节点)
    // 视为五转完成，使六转入口(:79)可显示；其它职业判定原样不动，零臆造零回归。
    if (jobid == 532) {
        var CannonSkillFactory = Java.type('org.gms.client.SkillFactory');
        var cannonH1 = CannonSkillFactory.getSkill(5341500);
        return cannonH1 != null && cm.getPlayer().getSkillLevel(cannonH1) > 0;
    }
    var list = FIFTH_JOB_SKILLS[jobid];
    if (!list) return false;
    var SkillFactory = Java.type('org.gms.client.SkillFactory');
    var player = cm.getPlayer();
    if (Number(jobid) === 1112) list = list.concat([400011142, 400011055, 400011088, 400011048]);
    for (var i = 0; i < list.length; i++) {
        var sk = SkillFactory.getSkill(list[i]);
        if (sk != null && player.getSkillLevel(sk) > 0) return true;
    }
    return false;
}

function grantSixthJobSkills(jobid) {
    if (archerAtLimit(jobid)) return 0;
    var list = SIXTH_JOB_SKILLS[jobid];
    if (!list) return 0;
    var SkillFactory = Java.type('org.gms.client.SkillFactory');
    var player = cm.getPlayer();
    var count = 0;
    for (var i = 0; i < list.length; i++) {
        try {
            var skill = SkillFactory.getSkill(list[i]);
            if (skill == null) continue;
            // 满级 30（TMS282 HexaCore common/maxLevel=30）
            player.changeSkillLevel(skill, 30, 30, -1);
            count++;
        } catch (e) {
            cm.dropMessage(5, "【六转系统】技能 " + list[i] + " 赋予失败: " + e);
        }
    }
    return count;
}
