/**
 * @description 学习技能
 */
var OldTitle = "#eBeiDou技能学习中心#n\r\n";
var status = -1;
var lastSkillInfo = null;
var resultType = "";
var batChoices = [];
var batNames = ["停用", "暗影蝙蝠", "饥饿蝙蝠"];

function start() {
    status = -1;
    lastSkillInfo = null;
    resultType = "";
    batChoices = [];
    action(1, 0, 0)
}

function action(mode, type, selection) {
    if (mode === 1) {
        status++;
    } else if (mode === -1) {
        status--;
    } else {
        cm.dispose();
        return;
    }

    if (status === 0) {
        showSkillList();
    } else if (status === 1) {
        handleSkillSelection(selection);
    } else if (status === 2) {
        handleResultSelection(selection);
    }
}

function showSkillList() {
    var player = cm.getPlayer();
    
    // 检查玩家技能状态
    var hasDoubleJump = player.getSkillLevel(4111006) > 0;
    var hasTeleport = player.getSkillLevel(2101002) > 0;
    var hasGroupPet = player.getSkillLevel(8) > 0;
    var hasMount = player.getSkillLevel(1004) > 0;
    
    var text = OldTitle;
    text += "点击技能自动完成：#n\r\n\r\n";
    text += "1. 学习技能（未学会时）\r\n";
    text += "2. 绑定到指定按键\r\n\r\n";
    text += "#b════════════════#k\r\n\r\n";
    
    // 根据技能状态显示不同的文本
    if (hasDoubleJump) {
        text += "#L0##b#s4111006# #q4111006##k (已学会，重新绑定#e-#n键)#l\r\n\r\n";
    } else {
        text += "#L0##b#s4111006# #q4111006##k (学习并绑定#e-#n键)#l\r\n\r\n";
    }
    
    if (hasTeleport) {
        text += "#L1##b#s2101002# #q2101002##k (已学会，重新绑定#e+#n键)#l\r\n\r\n";
    } else {
        text += "#L1##b#s2101002# #q2101002##k (学习并绑定#e+#n键)#l\r\n\r\n";
    }
    
    // 2026-12-10 新增：群宠(8) / 坐骑技能(1004)，绑定键位避开已有 - / +
    // 群宠(8) 是被动技能（SkillData.cpp:354 passive=(id%10000)/1000==0），拖不上键盘，只学习不绑键
    if (hasGroupPet) {
        text += "#L2##b#s8# #q8##k (已学会·被动无需按键)#l\r\n\r\n";
    } else {
        text += "#L2##b#s8# #q8##k (学习·被动无需按键)#l\r\n\r\n";
    }

    if (hasMount) {
        text += "#L3##b#s1004# #q1004##k (已学会，重新绑定#e8#n键)#l\r\n\r\n";
    } else {
        text += "#L3##b#s1004# #q1004##k (学习并绑定#e8#n键)#l\r\n\r\n";
    }

    batChoices = [];
    var job = player.getJob().getId();
    if (job === 1400 || job === 1410 || job === 1411 || job === 1412) {
        var bats = Java.type("org.gms.server.VSkillCast");
        var current = bats.batMode(player);
        text += "#e夜行者蝙蝠#n\r\n";
        if (current < 0) {
            text += "请先装备拳套，在允许召唤的地图施放 #q14001005#。\r\n";
        } else {
            text += "当前为 #b" + batNames[current] + "#k。每命中三次投掷，积攒一只蝙蝠。\r\n";
            text += "暗影能连跳，四转的饥饿优先攻击首领。切换会清空积攒，重召或换图后恢复暗影。\r\n";
            for (var i = 0; i <= (job === 1412 ? 2 : 1); ++i) {
                if (i === current) continue;
                batChoices.push(i);
                text += "#L" + (10 + i) + "##b" + batNames[i] + "#k#l  ";
            }
            text += "\r\n";
        }
    }
    text += "#L4#取消#l";
    
    cm.sendSimple(text);
}

function handleSkillSelection(selection) {
    var skillId, keyCode, skillName, keyName, keySymbol, needBind;
    if (selection >= 10 && selection <= 12) {
        var choice = selection - 10;
        if (batChoices.indexOf(choice) >= 0) {
            var changed = Java.type("org.gms.server.VSkillCast").setBatMode(cm.getPlayer(), choice);
            cm.sendOk(changed ? "当前蝙蝠模式为 #b" + batNames[choice] + "#k。" : "召唤或装备条件已变化，请重新确认。");
        }
        batChoices = [];
        cm.dispose();
        return;
    }
    
    switch (selection) {
        case 0:  // 二段跳
            skillId = 4111006;
            needBind = true;
            keyCode = 12;  // -键
            skillName = "#q4111006#";
            keyName = "#e-#n键";
            keySymbol = "#e-#n";
            break;
        case 1:  // 快速移动
            skillId = 2101002;
            needBind = true;
            keyCode = 13;  // +键
            skillName = "#q2101002#";
            keyName = "#e+#n键";
            keySymbol = "#e+#n";
            break;
        case 2:  // 群宠（被动技能：只学习，不绑定按键）
            skillId = 8;
            needBind = false;
            skillName = "#q8#";
            break;
        case 3:  // 坐骑技能（骑兽技能，非被动，可按键触发）
            skillId = 1004;
            needBind = true;
            keyCode = 9;  // 8键
            skillName = "#q1004#";
            keyName = "#e8#n键";
            keySymbol = "#e8#n";
            break;
        case 4:  // 取消
            cm.sendOk("#b已取消。#k");
            cm.dispose();
            return;
        default:
            cm.dispose();
            return;
    }
    
    // 保存技能信息
    lastSkillInfo = {
        skillId: skillId,
        keyCode: keyCode,
        skillName: skillName,
        keyName: keyName,
        keySymbol: keySymbol,
        needBind: needBind
    };
    
    // 处理技能学习和绑定
    var result = processSkill(skillId, keyCode, skillName, keyName, keySymbol, needBind);
    
    // 记录结果类型
    resultType = result.success ? "success" : "fail";
    
    // 显示结果
    showResult(result);
}

function showResult(result) {
    var text = OldTitle;
    text += "#b════════════════#k\r\n";
    
    if (result.success) {
        text += "#e操作结果#n\r\n";
        text += "#b════════════════#k\r\n\r\n";
        text += result.message;
        text += "\r\n\r\n#b════════════════#k\r\n\r\n";
        text += "#L0#再学其他技能#l\r\n";
        text += "#L1#完成#l";
    } else {
        text += "#r操作失败#n\r\n";
        text += "#b════════════════#k\r\n\r\n";
        text += result.message;
        text += "\r\n\r\n#b════════════════#k\r\n\r\n";
        text += "#L0#再试一次#l\r\n";
        text += "#L1#返回#l\r\n";
        text += "#L2#取消#l";
    }
    
    cm.sendSimple(text);
}

function handleResultSelection(selection) {
    if (resultType === "success") {
        if (selection === 0) {
            // 继续学习其他技能
            status = 0;
            showSkillList();
        } else if (selection === 1) {
            // 完成并关闭窗口
            cm.sendOk("#b操作完成。#k");
            cm.dispose();
        }
    } else if (resultType === "fail") {
        if (selection === 0) {
            // 重新尝试
            if (lastSkillInfo !== null) {
                var result = processSkill(
                    lastSkillInfo.skillId,
                    lastSkillInfo.keyCode,
                    lastSkillInfo.skillName,
                    lastSkillInfo.keyName,
                    lastSkillInfo.keySymbol,
                    lastSkillInfo.needBind
                );
                resultType = result.success ? "success" : "fail";
                showResult(result);
            } else {
                status = 0;
                showSkillList();
            }
        } else if (selection === 1) {
            // 返回技能列表
            status = 0;
            showSkillList();
        } else if (selection === 2) {
            // 取消
            cm.sendOk("#b已取消。#k");
            cm.dispose();
        }
    }
}

// 处理技能学习和绑定的主函数
function processSkill(skillId, keyCode, skillName, keyName, keySymbol, needBind) {
    var player = cm.getPlayer();
    var messages = [];
    var success = true;
    var alreadyLearned = false;
    
    // 检查是否已学习技能
    var hasSkill = player.getSkillLevel(skillId) > 0;
    
    if (!hasSkill) {
        // 学习技能 - 直接学习，跳过职业检查
        var learnResult = learnSkill(skillId, skillName);
        if (learnResult.success) {
            messages.push(learnResult.message);
        } else {
            messages.push("#r学习失败：" + learnResult.message + "#k");
            success = false;
        }
    } else {
        messages.push("#g已学会" + skillName + "。#k");
        alreadyLearned = true;
    }
    
    // 绑定技能：被动技能（如群宠）无需绑定，直接跳过
    if (success && needBind) {
        var bindResult = bindSkill(skillId, skillName, keyCode, keyName, keySymbol, alreadyLearned);
        if (bindResult.success) {
            messages.push(bindResult.message);
        } else {
            messages.push("#r绑定失败：" + bindResult.message + "#k");
            success = false;
        }
    }
    
    return {
        success: success,
        message: messages.join("\r\n\r\n")
    };
}

// 学习技能的函数 - 修改版，跳过职业检查
function learnSkill(skillId, skillName) {
    var player = cm.getPlayer();
    
    if (player.getSkillLevel(skillId) > 0) {
        return {success: true, message: "#g已学会" + skillName + "。#k"};
    }
    
    try {
        var SkillFactory = Java.type('org.gms.client.SkillFactory');
        var skill = SkillFactory.getSkill(skillId);
        
        if (skill == null) {
            return {success: false, message: "技能不存在"};
        }
        
        // 获取技能最大等级
        var maxLevel = 20;
        try {
            var wzMax = skill.getMaxLevel();
            if (wzMax > 0) {
                maxLevel = wzMax;
            }
        } catch (e) {
            maxLevel = 20;
        }
        // 2026-12-10：群宠(8)/坐骑(1004) WZ 实际最大等级为 1，强制 1 级，避免误设成 20
        if (skillId === 8 || skillId === 1004) {
            maxLevel = 1;
        }
        
        // 直接学习技能，不检查职业限制
        player.changeSkillLevel(skill, maxLevel, maxLevel, -1);
        
        return {
            success: true, 
            message: "#g学会" + skillName + "#k\r\n" +
                     "等级：" + maxLevel + "/" + maxLevel
        };
        
    } catch (e) {
        return {success: false, message: "学习出错：" + e.toString()};
    }
}

// 绑定技能的函数
function bindSkill(skillId, skillName, keyCode, keyName, keySymbol, alreadyLearned) {
    var player = cm.getPlayer();
    
    if (player.getSkillLevel(skillId) <= 0) {
        return {success: false, message: "还未学习此技能"};
    }
    
    try {
        var KeyBinding = Java.type('org.gms.client.keybind.KeyBinding');
        var javaKeyBinding = new KeyBinding(1, skillId);
        
        player.changeKeybinding(keyCode, javaKeyBinding);
        
        var message = "";
        if (alreadyLearned) {
            message = "#g重新绑定" + skillName + "到" + keyName + "#k";
        } else {
            message = "#g绑定" + skillName + "到" + keyName + "#k";
        }
        
        message += "\r\n按键：" + keySymbol + "键";
        message += "\r\n#e注意：#n换线后才能看到键位变化";
        
        return {success: true, message: message};
        
    } catch (e1) {
        try {
            var KeyBinding = Java.type('org.gms.client.keybind.KeyBinding');
            var javaKeyBinding = new KeyBinding(1, skillId);
            
            if (typeof player.setKeybinding === 'function') {
                player.setKeybinding(keyCode, javaKeyBinding);
            } else if (typeof player.setKeyBinding === 'function') {
                player.setKeyBinding(keyCode, javaKeyBinding);
            } else if (typeof player.updateKeybinding === 'function') {
                player.updateKeybinding(keyCode, javaKeyBinding);
            } else {
                return {success: false, message: "不支持绑定功能"};
            }
            
            var message = "";
            if (alreadyLearned) {
                message = "#g重新绑定" + skillName + "到" + keyName + "#k";
            } else {
                message = "#g绑定" + skillName + "到" + keyName + "#k";
            }
            
            message += "\r\n按键：" + keySymbol + "键";
            message += "\r\n#e注意：#n换线后才能看到键位变化";
            
            return {success: true, message: message};
            
        } catch (e2) {
            return {success: false, message: "绑定出错：" + e2.toString()};
        }
    }
}
