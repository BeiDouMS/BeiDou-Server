/* ==================
 脚本类型: 跑商
 版权：金华枫叶团队     
 联系扣扣：1848350048
 =====================
 */
/*蛇皮,桌布,野猪尖牙,蝙蝠翅膀*/
var arr_kills = Array(4000034,4000035,4000020,4000042);
/*道符,火独眼尾,风独眼尾,鳄鱼皮*/
var arr_kills5 = Array(4000008,4000007,4000013,4000032);
var num_huan = 4;
var r_gold = num_huan*10000;
var r_cash = 1000;
var r_exprate = 50000;

var obj_date = new Date();
var rdate = obj_date.getDate();

function GetKillItem(arr_kills){
	var index = rdate%(arr_kills.length-1);
	return arr_kills[index];
}


var status = 0;
function start() {
    status = -1;
    action(1, 0, 0);
}

function action(mode, type, selection) {
    if (mode == -1) {
        cm.dispose();
    } else {
        if (mode == 0) {
            cm.dispose();
            return;
        }
        if (mode == 1)
            status++;
        if (status == 0) {
            var txt = "";

            if (cm.getBossLog('每日跑商') == 3) {
                txt = "\t\t\t\t#e"+毛球+"每日跑商第四环"+毛球+"#k#n\r\n";
				txt += "收集任务物品：\r\n";
                txt += "#v"+GetKillItem(arr_kills)+"# #z"+GetKillItem(arr_kills)+"# [#r#c"+GetKillItem(arr_kills)+"##k/100] "+正在进行中+"\r\n";
                txt += ""+奖励+"\r\n";
				txt += "金币："+r_gold+"\r\n\r\n";
				txt += "点券："+r_cash+"\r\n";
				txt += "经验值：等级 X "+r_exprate+"\r\n";
				txt += "#L1##b"+红色箭头+"提交完成任务#l\r\n";
                cm.sendSimple(txt);
            }else{
				if (cm.getBossLog('每日跑商') < 3) {
				txt += "\t\t\t\t"+正在进行中+"\r\n";
				txt += "地图告知：\r\n";
                txt += "魔法密林 - NPC 道具制造者 易德\r\n";
				txt += "接第三环跑商任务完成后再来找我接第四环跑商任务哦！\r\n";
                cm.sendOk(txt);
                cm.dispose();
				}else{
				txt += "你已经完成了每日跑商第四环 "+完成+"\r\n\r\n";
				txt += "\t\t\t\t#e"+毛球+"每日跑商第五环"+毛球+"#k#n\r\n\r\n";
				txt += "第五环地图：\r\n";
                txt += "废弃都市 - NPC 网管马龙\r\n";
				txt += "收集任务物品：\r\n";
				txt += "#v"+GetKillItem(arr_kills5)+"# #z"+GetKillItem(arr_kills5)+"# [#r#c"+GetKillItem(arr_kills5)+"##k/100]\r\n";
                cm.sendOk(txt);
                cm.dispose();
				}
            }
        }else if (status == 2) {
			if (cm.getMeso() >= 10000){
				cm.gainMeso(-10000);
                cm.warp(110020001);
                cm.dispose();
			}else{
                cm.sendOk("1万金币不足");
                cm.dispose();
			}

        } else if (selection == 1) {
            if (cm.haveItem(GetKillItem(arr_kills),100)){
				if (!cm.checkNumSpace(0, 3)) {
					cm.sendOk("背包空间不足3格");
					cm.dispose();
					return;
				}
                cm.setBossLog('每日跑商');
                cm.gainItem(GetKillItem(arr_kills), -100);
                cm.gainMeso(r_gold);//加减金币
                cm.gainNX(r_cash);//给点卷
                cm.gainItem(4000435, 1);//给联盟钥匙
                cm.gainExp(cm.getLevel()*r_exprate);//给经验
				
				cm.worldMessage(6,"玩家：【"+cm.getName()+"】每日跑商第四环-完成√");
                cm.sendOk("跑商第四环完成√\r\n然后你去废弃都市 - NPC 网管马龙/进行第五环！");
                cm.dispose();
            }else{
                cm.sendOk("请收集任务物品，集齐够了再来找我提交任务领取丰厚奖励！");
                cm.dispose();
            }
        }else if (selection == 2) {
                cm.sendYesNo("快速传送至所需物品怪物地图：（螃蟹海滩）  需要花费1万金币哦！");
        }
    }
}
var 奖励 = "#fUI/CashShop/CSDiscount/bonus#";
var 经验值 = "#fUI/UIWindow/QuestIcon/8/0#";
var 金币 = "#fUI/UIWindow/QuestIcon/7/0#";
var 红色箭头 = "#fEffect/CharacterEff/1112908/0/1#";  
var 大红星 = "#fEffect/CharacterEff.img/1022223/1/0#";
var 正在进行中 = "#fUI/UIWindow/Quest/Tab/enabled/1#";
var 毛球 = "#fUI/ChatBalloon.img/pet/12/nw#";
var 点券 = "#fUI/CashShop/CashItem/0#";
var 完成 = "#fUI/UIWindow/Quest/Tab/enabled/2#";