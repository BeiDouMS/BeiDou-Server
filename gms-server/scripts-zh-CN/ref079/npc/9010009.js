/* ==================
 脚本类型: 跑商
 版权：金华枫叶团队     
 联系扣扣：1848350048
 =====================
 */
/*蝴蝶结,绿水灵珠,猪血管,花蘑菇盖*/
var arr_kills = Array(4000002,4000010,4001343,4000001);
var num_huan = 1;
var r_gold = num_huan*10000;
var r_cash = 1000;
var r_exprate = 50000;

/*绿蘑菇盖,刺蘑菇盖,三眼章鱼触角,叶子*/
var arr_kills2 = Array(4000012,4000015,4000006,4000005);
/*鸡爪,鸭蛋,蓝水灵大水珠,羊毛*/
var arr_kills3 = Array(4000187,4000188,4000189,4000037);
/*蛇皮,桌布,野猪尖牙,蝙蝠翅膀*/
var arr_kills4 = Array(4000034,4000035,4000020,4000042);
/*道符,火独眼尾,风独眼尾,鳄鱼皮*/
var arr_kills5 = Array(4000008,4000007,4000013,4000032);
/*玩具熊猫的棉花团,齿轮,山羊角,石板*/
var arr_kills6 = Array(4000106,4000115,4000190,4000197);
/*火野猪尖牙,香蕉,猴子娃娃,星光精灵的星块*/
var arr_kills7 = Array(4000024,4000029,4000026,4000059);
/*稻草玩偶,奇妙的药,三尾狐的尾巴,老虎脚印*/
var arr_kills8 = Array(4000286,4000036,4000172,4000170);
/*四种独角狮子尾*/
var arr_kills9 = Array(4000070,4000071,4000074,4000072);
/*便宜的电池,莱西毛球,橡木甲虫角,白狼之尾*/
var arr_kills10 = Array(4000111,4000226,4000236,4000052);

var obj_date = new Date();
var rdate = obj_date.getDate();

function GetKillItem(arr_kills){
	var index = rdate%(arr_kills.length-1);
	return arr_kills[index];
}

var 奖励 = "#fUI/CashShop/CSDiscount/bonus#";
var 经验值 = "#fUI/UIWindow/QuestIcon/8/0#";
var 金币 = "#fUI/UIWindow/QuestIcon/7/0#";
var 红色箭头 = "#fEffect/CharacterEff/1112908/0/1#";  //彩光3
var 大红星 = "#fEffect/CharacterEff.img/1022223/1/0#";
var 正在进行中 = "#fUI/UIWindow/Quest/Tab/enabled/1#";
var 毛球 = "#fUI/ChatBalloon.img/pet/12/nw#";
var 点券 = "#fUI/CashShop/CashItem/0#";
var 完成 = "#fUI/UIWindow/Quest/Tab/enabled/2#";
var 警钟 = "#fUI/Basic/BtClaim/normal/0#";
var 商品已售空 = "#fUI/CashShop/GuideWords/0#";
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
            if (cm.getBossLog('每日跑商') < 1) {
            //if (cm.getPS() == 0){// cm.getPS()  的意思是 读取跑商值如果等于0 就得出他没有开始跑商 就运行他进行第一环跑商!
				txt = "\t\t\t\t#e"+毛球+"每日跑商第一环"+毛球+"#k#n\r\n";
                txt += "收集任务物品：\r\n";
                txt += "#v"+GetKillItem(arr_kills)+"# #z"+GetKillItem(arr_kills)+"# [#r#c"+GetKillItem(arr_kills)+"##k/100] "+正在进行中+"\r\n";
                txt += ""+奖励+"\r\n";
				txt += "金币："+r_gold+"\r\n\r\n";
				txt += "点券："+r_cash+"\r\n";
				txt += "经验值：等级 X "+r_exprate+"\r\n";
				txt += "#L1##b"+红色箭头+"提交完成任务#l\r\n";
                cm.sendSimple(txt);
            }else if(cm.getBossLog('每日跑商') == 1){
                txt += "你已经完成了每日跑商第一环 "+完成+"\r\n";
                txt += "\t\t\t\t#e"+毛球+"每日跑商第二环"+毛球+"#k#n\r\n\r\n";
				txt += "第二环地图：\r\n";
				txt += "射手村 - NPC 阿得拉\r\n";// 9209000
                txt += "收集任务物品：\r\n";
				txt += "#v"+GetKillItem(arr_kills2)+"# #z"+GetKillItem(arr_kills2)+"# [#r#c"+GetKillItem(arr_kills2)+"##k/100]\r\n";
                cm.sendOk(txt);
                cm.dispose();
            }else if(cm.getBossLog('每日跑商') == 2){
                txt += "你已经完成了每日跑商第二环 "+完成+"\r\n";
                txt += "\t\t\t\t#e"+毛球+"每日跑商第三环"+毛球+"#k#n\r\n\r\n";
				txt += "第三环地图：\r\n";
                txt += "魔法密林 - NPC 道具制造易德!\r\n";// 1032002
				txt += "#v"+GetKillItem(arr_kills3)+"# #z"+GetKillItem(arr_kills3)+"# [#r#c"+GetKillItem(arr_kills3)+"##k/100]\r\n";
                cm.sendOk(txt);
                cm.dispose();
            }else if(cm.getBossLog('每日跑商') == 3){
                txt += "你已经完成了每日跑商第三环 "+完成+"\r\n";
                txt += "\t\t\t\t#e"+毛球+"每日跑商第四环"+毛球+"#k#n\r\n\r\n";
				txt += "第四环地图：\r\n";
                txt += "勇士部落 - 仓库管理员 王先生!\r\n";// 1022005
				txt += "#v"+GetKillItem(arr_kills4)+"# #z"+GetKillItem(arr_kills4)+"# [#r#c"+GetKillItem(arr_kills4)+"##k/100]\r\n";
                cm.sendOk(txt);
                cm.dispose();
            }else if(cm.getBossLog('每日跑商') == 4){
                txt += "你已经完成了每日跑商第四环 "+完成+"\r\n";
                txt += "\t\t\t\t#e"+毛球+"每日跑商第五环"+毛球+"#k#n\r\n\r\n";
				txt += "第五环地图：\r\n";
                txt += "废弃都市 - NPC 网管马龙\r\n";// 1052012
				txt += "#v"+GetKillItem(arr_kills5)+"# #z"+GetKillItem(arr_kills5)+"# [#r#c"+GetKillItem(arr_kills5)+"##k/100]\r\n";
                cm.sendOk(txt);
                cm.dispose();
            }else if(cm.getBossLog('每日跑商') == 5){
                txt += "你已经完成了每日跑商第五环 "+完成+"\r\n";
                txt += "\t\t\t\t#e"+毛球+"每日跑商第六环"+毛球+"#k#n\r\n\r\n";
				txt += "第六环地图：\r\n";
                txt += "林中之城 - NPC 仓库管理员 吴先生\r\n";// 1061008
				txt += "#v"+GetKillItem(arr_kills6)+"# #z"+GetKillItem(arr_kills6)+"# [#r#c"+GetKillItem(arr_kills6)+"##k/100]\r\n";
                cm.sendOk(txt);
                cm.dispose();
            }else if(cm.getBossLog('每日跑商') == 6){
                txt += "你已经完成了每日跑商第六环 "+完成+"\r\n";
                txt += "\t\t\t\t#e"+毛球+"每日跑商第七环"+毛球+"#k#n\r\n\r\n";
				txt += "第七环地图：\r\n";
                txt += "射手公园 - NPC 仓库管理员 李先生\r\n";// 1012009
				txt += "#v"+GetKillItem(arr_kills7)+"# #z"+GetKillItem(arr_kills7)+"# [#r#c"+GetKillItem(arr_kills7)+"##k/100]\r\n";
                cm.sendOk(txt);
                cm.dispose();
            }else if(cm.getBossLog('每日跑商') == 7){
                txt += "你已经完成了每日跑商第七环 "+完成+"\r\n";
                txt += "\t\t\t\t#e"+毛球+"每日跑商第八环"+毛球+"#k#n\r\n\r\n";
				txt += "第八环地图：\r\n";
                txt += "里恩 - NPC 仓库管理员 普斯拉\r\n";// 1200000
				txt += "#v"+GetKillItem(arr_kills8)+"# #z"+GetKillItem(arr_kills8)+"# [#r#c"+GetKillItem(arr_kills8)+"##k/100]\r\n";
                cm.sendOk(txt);
                cm.dispose();
            }else if(cm.getBossLog('每日跑商') == 8){
                txt += "你已经完成了每日跑商第八环 "+完成+"\r\n";
                txt += "\t\t\t\t#e"+毛球+"每日跑商第九环"+毛球+"#k#n\r\n\r\n";
				txt += "第九环地图：\r\n";
                txt += "玩具城 - NPC 仓库管理员 舍琵\r\n";// 2041008
				txt += "#v"+GetKillItem(arr_kills9)+"# #z"+GetKillItem(arr_kills9)+"# [#r#c"+GetKillItem(arr_kills9)+"##k/100]\r\n";
                cm.sendOk(txt);
                cm.dispose();
            }else if(cm.getBossLog('每日跑商') == 9){
                txt += "你已经完成了每日跑商第九环 "+完成+"\r\n";
                txt += "\t\t\t\t#e"+毛球+"每日跑商第十环"+毛球+"#k#n\r\n\r\n";
				txt += "第九环地图：\r\n";
                txt += "神木村 - NPC 仓库管理员 寇斯库!\r\n";// 2080005
				txt += "#v"+GetKillItem(arr_kills10)+"# #z"+GetKillItem(arr_kills10)+"# [#r#c"+GetKillItem(arr_kills10)+"##k/100]\r\n";
				txt += "#r"+警钟+"跑商任务升级飞快#k#n\r\n";
                cm.sendOk(txt);
                cm.dispose();
            }else{
                txt += "你已经完成了每日跑商第十环 "+完成+"\r\n\r\n";
				txt += "\t\t\t\t#e"+毛球+"剧情完结"+毛球+"#k#n\r\n\r\n";
				txt += ""+商品已售空+"\r\n";
				txt += "恭喜您完成今日所有跑商任务：\r\n";
				txt += "明日再战，我还在这里等你！\r\n";
                cm.sendOk(txt);
                cm.dispose();
			}
        }else if (status == 2) {
			if (cm.getMeso() >= 10000){//这个 是判断条件   对了才输出里面的。
				cm.gainMeso(-10000);	//加减点券
                cm.warp(104010001);
                cm.dispose();
			}else{
                cm.sendOk("金币不足1万");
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
				
				cm.worldMessage(6,"玩家：【"+cm.getName()+"】每日跑商第一环-完成√");
                cm.sendOk("跑商第一环完成√\r\n然后你去射手村 - NPC 阿得拉/进行第二环！");
                cm.dispose();
            }else{
                cm.sendOk("请收集任务物品，集齐够了再来找我提交任务领取丰厚奖励！");
                cm.dispose();
            }
        }else if (selection == 2) {
                cm.sendYesNo("快速传送至所需物品怪物地图：（猪的海岸）  需要花费1万金币哦！");
        }
    }
}
