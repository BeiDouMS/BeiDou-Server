var FY0 = "┏━━━━━━━━━━━┓";
var FY1 = "┃       079MAX4       ┃";
var FY2 = "┃ 脚本仿制  　定制脚本 ┃";
var FY3 = "┃ 技术支持 　 游戏顾问 ┃";
var FY4 = "┃ ＷＺ添加　  地图制作 ┃";
var FY5 = "┃ 售登陆器    售下载器 ┃";
var FY6 = "┣━━━━━━━━━━━┫";
var FY7 = "┃唯一QQ: 782772124┃";
var FY8 = "┗━━━━━━━━━━━┛";
var FY9 = "怀旧岛单机交流群免费分享";


var 小金币 = "#fUI/UIWindow.img/Item/BtCoin/normal/0#";
var 点券图标 = "#fUI/CashShop/CashItem/0#";
var 小new = "#fUI/CashShop.img/CSEffect/new/0#";
var 皇冠 = "#fUI/UIWindow.img/UserList/Guild/GuildRank/icon0#";

var chosenMap = -1;
var monsters = 0;
var towns = 0;
var bosses = 0;
var fuben = 0;
function start() {
    status = -1;
    action(1, 0, 0);
}
function action(mode, type, selection) {
    if (mode == -1) {
       
        cm.dispose();
    } else {
        if (status >= 0 && mode == 0) {
            cm.sendOk("#b好的,下次再见.");
            cm.dispose();
            return;
        }
        if (mode == 1) {
            status++;
        } else {
            status--;
        }
        if (status == 0) {

		if(cm.getPlayer().getMapId()==180000001)
			{
				cm.dispose();
				cm.openNpc(9900005);
				return;
			}
		
		
			var add ="                 #L99##d你好！"+cm.getChar().getName()+"#l\r\n\r\n";
            add +=   "#r                [#d 今日活跃度：#d[#b"+cm.getBossLog("活跃度")+"/100#d]点 #r]\r\n"; 
			add +=   "          "+小金币+"#d 点券余额：#b"+cm.getCSPoints(1)+"   "+点券图标+"#d 元宝余额：#b"+cm.getmoneyb()+"\r\n";
			add +=   "#L5#"+zzz+" #d杂货商店#l    #L0#"+zzz+" 回到主城#l    #L1#"+zzz+" 快捷传送#l\r\n\r\n";   
			add += ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
						add +=   "#L901#"+小new+" #r新人学院 #b[服务器介绍/新手礼包/新手福利]#l\r\n";
			add +=   "#L923#"+正方箭头+" #r主线任务#l    #L1688#"+正方箭头+" #d职业菜单#l    #L902#"+正方箭头+"#d 日常中心#l\r\n";
			add +=   "#L911#"+正方箭头+" #d抽奖大厅#l    #L906#"+正方箭头+" #d副本大厅#l    #L910#"+正方箭头+" #d制作大厅#l\r\n\r\n";
			add +=   "#L905#"+正方箭头+" #d强化中心#b [强化/翅膀/血盟/鉴定/洗练/镶嵌/砸卷]#l\r\n";
			add +=   "#L909#"+正方箭头+" #d兑换中心#l    #L995#"+正方箭头+" #d副职业系统#l  #L907#"+正方箭头+" #d工具大全#l\r\n";
			add +=   "#L929#"+正方箭头+" #d成就系统#l    #L912#"+正方箭头+" #d开箱大师#l    #L988#"+正方箭头+" #d时装中心#l\r\n";
			add +=   "#L916#"+正方箭头+" #d卡片系统#l    #L922#"+正方箭头+" #d分解系统#l    #L925#"+正方箭头+" #d回收中心#l\r\n";			
			add +=   "#L1002#"+正方箭头+" #d转生系统#l    #L1003#"+正方箭头+" #d枫叶换点#l    #L1004#"+正方箭头+" #d技能中心#l\r\n";				
			add +=   "#L914#"+正方箭头+" #d银行系统#l    #L915#"+正方箭头+" #d氪金中心#l    #L918#"+正方箭头+" #d娱乐中心#l\r\n\r\n";
			add += ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
			add += "             #L1088#"+皇冠+" 全 服 排 行 榜 "+皇冠+"#l\r\n";
			
							
		if (cm.getPlayer().isGM()) {
			
			add += "#d- - - - - - G M 控 制 台 - - - - - -\r\n"
			add += "   在线人数："+(cm.在线人数()+0)+"     \r\n"
		
		add += "\t#L73##d"+小黄星+"刷 金 币#l";
		add += "#L75##d"+小黄星+"刷 点 卷#l";
		add += "#L76##d"+小黄星+"刷新地图#l\r\n";
		add += "\t#L903##d"+小黄星+"高级检索#l";
		add += "#L1012##d"+小黄星+"在线玩家#l";
		add += "#L78##d"+小黄星+"全能转职#l\r\n";
		add += "\t#L79##d"+小黄星+"回到起点#l";
		add += "#L801##d"+小黄星+"回到新手#l";
		add += "#L811##d"+小黄星+"给记录#l\r\n";
		add += "#L558##d"+小黄星+"UI快捷查询#l";
		add += "#L9999##d"+小黄星+"测试2#l";
		
		}
        cm.sendSimple(add);

//------------------------------------------------------------------------

        } else if (status == 1) {
		if (selection == 269) {
				cm.dispose();
				cm.openNpc(3003332,  "戒指升星");
        }if (selection == 272) {
				cm.dispose();
				cm.openNpc(3003332,  "推广奖励");
        }
		if (selection == 1001) {
				cm.dispose();
				cm.openNpc(3003332,  "师徒系统");
        }
		if (selection == 9999) 
		{
				cm.开启豆豆(1);
				cm.sendOk("1");
				cm.dispose();
        }
		if (selection == 811) {
				
				cm.dispose();
				cm.openNpc(3003332,  "灵魂宝戒_装备吸收");
        }
		if (selection == 929) {
				
				cm.dispose();
				cm.openNpc(3003332,  "成就系统");
        }
		if (selection == 995) {
				cm.dispose();
				cm.openNpc(2159405,  "副职业");
        }
		if (selection == 990) {
				cm.dispose();
				cm.openNpc(2050008,  "军衔_首页");
        }
		if (selection == 271) 
		{
				cm.dispose();
				cm.openNpc(3003332,  "打工系统");
        }
		if (selection == 988) 
		{
				cm.dispose();
				cm.openNpc(9031000);
        }
		if (selection == 1088) 
		{
				cm.dispose();
				cm.openNpc(3000010,  "综合排行");
        }
		if (selection == 1003) 
		{
				cm.dispose();
				cm.openNpc(9000041,  "枫叶换点");
        }
		if (selection == 558) 
		{
				cm.dispose();
				cm.openNpc(3003332,  "UI快捷查询");
        }
		if (selection == 1002) 
		{
				cm.dispose();
				cm.openNpc(3003332,  "转生_首页");
        }
		if (selection == 1004) 
		{
				cm.dispose();
				cm.openNpc(3003332,  "神技学习");
        }
		if (selection == 918) 
		{
				cm.dispose();
				cm.openNpc(3003332,  "娱乐中心");
        }
		if (selection == 925) 
		{
				cm.dispose();
				cm.openNpc(3003332,  "回收中心");
        }
		if (selection == 910) 
		{
				cm.dispose();
				cm.openNpc(9031005,  "制作大厅传送");
        }
		if (selection == 912) 
		{
				cm.dispose();
				cm.openNpc(1500005,  "开箱大师");
        }
		if (selection == 915) 
		{
				cm.dispose();
				cm.openNpc(9031005,  "氪金中心");
        }
		if (selection == 921) 
		{
				cm.dispose();
				cm.openNpc(9031005,  "破功中心");
        }
		if (selection == 922) 
		{
				cm.dispose();
				cm.openNpc(9031005,  "分解系统");
        }
		if (selection == 923) 
		{
				cm.dispose();
				cm.openNpc(9031005,  "主线任务主页");
        }
		if (selection == 920) 
		{
				cm.dispose();
				cm.openWeb("https://qm.qq.com/cgi-bin/qm/qr?k=S1FjaVrs25a0o88dEClpkbVUz6_V34Nq&jump_from=webapi&authKey=hQBWCIkSz/eMLf6b9k3M4D3BHrAWaiJB5CkqQtTs53jRiQ/SQ7wdLW/IQSah07VJ");
        }
		if (selection == 911) 
		{
				cm.dispose();
				cm.openNpc(9100109,  "抽奖大厅传送");
        }
		if (selection == 914) 
		{
				cm.dispose();
				cm.openNpc(9390109,  "银行");
        }
		if (selection == 907) 
		{
				cm.dispose();
				cm.openNpc(9390103,  "工具大全");
        }
		if (selection == 916) 
		{
				cm.dispose();
				cm.openNpc(9390103,  "怪物卡片菜单");
        }
		if (selection == 913) 
		{
				cm.dispose();
				cm.openNpc(9390103,  "CDK");
        }
		if (selection == 906) 
		{
				cm.dispose();
				cm.warp(802000101, 0);
        }
		if (selection == 908) 
		{
				cm.dispose();
				cm.openNpc(9000154,  "活动中心");
        }
		if (selection == 909) 
		{
				cm.dispose();
				cm.openNpc(9000154,  "兑换中心");
        }
		if (selection == 905) 
		{
				cm.dispose();
				cm.openNpc(3003332,  "强化中心");
        }
		if (selection == 903) {
				cm.dispose();
				cm.openNpc(3003332,  "高级检索");
        }
		if (selection == 270) {
				cm.dispose();
				cm.openNpc(3003332,  "在线奖励");
        }
		
		if (selection == 28) {
				cm.dispose();
				cm.openNpc(9900004, 999);
        }
		if (selection == 9310022) {//钓鱼
				cm.dispose();
				cm.openNpc(9310022);
        }
		if (selection == 99633) {//回去自由
				cm.dispose();
				cm.openNpc(9040004);
        }
		if (selection == 1511) {
				cm.dispose();
				cm.openNpc(3003332, 1511);
        }
		if (selection == 9963) {
				cm.dispose();
				cm.openNpc(3003332, "充值CDK");
        }
if (selection == 963) {
				cm.dispose();
				cm.openNpc(9900004, 963);
        }
		if (selection == 964) {
				cm.dispose();
				cm.openNpc(9900004, 964);
        }
		if (selection == 144) {
				cm.dispose();
				cm.openNpc(3003332, 144);
        }
		if (selection == 0) {
				cm.dispose();
				cm.warp(910000000);//回到自由
/* 				cm.changeMusic("BgmGL.img/GrandmastersGauntlet");
				cm.给指定地图发公告(910000000,"国王 "+cm.getPlayer().getName()+" 降临自由市场, 战歌响起,众臣跪拜!",5120008);
				cm.喇叭(1,"国王 "+cm.getPlayer().getName()+" 降临自由市场,战歌响起,众臣跪拜!"); */
	    }

	    if (selection == 1) {
				cm.dispose();
                cm.openNpc(2060102, "万能传送");
	    }

		if (selection == 70) {
				cm.dispose();
				cm.openNpc(9900004, 70);
        }

		if (selection == 71) {
				cm.dispose();
				cm.openNpc(9900004, 71);
        }
		if (selection == 72) {
				cm.dispose();
				cm.openNpc(3003332, 722);
        }
		if (selection == 62) {
				cm.dispose();
				cm.openNpc(9900004, 72 );

        }
		if (selection == 73) {
            cm.dispose();
            cm.gainMeso(210000000);
			cm.sendOk("系统判断你是管理员：恭喜你获得了2.1E金币!");
			
		}
		if (selection == 74) {
				cm.dispose();
				cm.openNpc(3003332, 74);
        }
		if (selection == 75) {
            cm.dispose();
            cm.gainNX(999999);
			cm.sendOk("系统判断你是管理员：恭喜你获得了999999点卷!");
			
		}
		if (selection == 76) {
			cm.dispose();
			cm.刷新地图();
			cm.sendOk("系统判断你是管理员：当前地图状态已经刷新!");
			
        }
				if (selection == 77) {
		    cm.dispose();
            cm.刷新状态();
			cm.sendOk("系统判断你是管理员：当前状态已经刷新!");
			
		}
		if (selection == 78) {
				cm.dispose();
                cm.openNpc(9900004, "随身仓库");
		
        }
		if (selection == 79) {
            cm.dispose();
            cm.warp("http://wpa.qq.com/msgrd?V=1&Uin=1342041396&Site");	
			cm.sendOk("系统判断你是管理员：送你回到出生地方!");
			
		}
	    if (selection == 80) {
				cm.dispose();
                cm.openNpc(3003332, "怪物爆率");
	    }
        if (selection == 801) {
				cm.dispose();
                cm.openNpc(3003332, "回到新手");
	    }
        if (selection == 902) {
				cm.dispose();
                cm.openNpc(1300009, "日常中心");
	    }
	    if (selection == 3) {
				cm.dispose();
                cm.openNpc(3003332, "快速洗血");
	    }
	    if (selection == 524) {
				cm.dispose();
                cm.openNpc(3003332, "一键满技能");
	    }
	    if (selection == 4) {
				cm.dispose();
                cm.openNpc(3003332, "综合排行");
	    }

	    if (selection == 5) {
				cm.dispose();
                cm.openNpc(3003332, "快捷商店");
	    }

	    if (selection == 6) {
				cm.dispose();
                cm.openNpc(3003332, "快速转职");
		
        }
	    if (selection == 7) {
				cm.dispose();
				cm.openNpc(9310070);

        }
	    if (selection == 8) {
				cm.dispose();
                cm.openNpc(3003332, "师徒系统");
        }
		
	    if (selection == 9) {
				cm.dispose();
				cm.openNpc(9010009);
        }
		
	    if (selection == 10) {
				cm.dispose();
                cm.openNpc(3003332, "双倍购买");

        }
	    if (selection == 11) {
				cm.dispose();
                cm.openNpc(2101018);

        }
	    if (selection == 1688) {
				cm.dispose();
                cm.openNpc(3003332, "职业菜单");

        }
	    if (selection == 901) {
				cm.dispose();
                cm.openNpc(3003332, "新人菜单");

        }
	    if (selection == 12) {
				cm.dispose();
                cm.openNpc(3003332, "推广商店");
		
        }
 	    if (selection == 13) {
				cm.dispose();
                cm.openNpc(3003332, "氪金中心");
		
        }
	    if (selection == 15) {
				cm.dispose();
                cm.openNpc(9330078);

        }
		if (selection == 16) {
				cm.dispose();
                cm.openNpc(9330079, 300);
				
        }
			
		if (selection == 17) {
				cm.dispose();
                cm.openNpc(3003332, "新人礼包");

        }

		if (selection == 18) {
			cm.dispose();
                cm.openNpc(3003332, "背包清理");

        }	
			
		if (selection == 19) {
				cm.dispose();
                
				cm.openNpc(3003332, "每日签到");
				

        }
			
		if (selection == 20) {
				cm.dispose();
                cm.openNpc(3003332, "等级奖励");

        }
			
		if (selection == 21) {
			cm.dispose();
                cm.openNpc(3003332, "合成中心");

        }
			
			
		if (selection == 23) {
				cm.dispose();
				cm.openNpc(3003332, "大姐大租借装备");

        }
			
		if (selection == 24) {
				cm.dispose();
				cm.openNpc(9330079, "概率制作");

        }
			
		if (selection == 25) {
				cm.dispose();
				cm.openNpc(9900004, "快捷转职");

        }
			
		if (selection == 26) {
				cm.dispose();
				cm.openNpc(3003332, "学习技能");

        }
		
		if (selection == 7899) {
				cm.dispose();
				cm.openNpc(9900004, "血装");

        }
		if (selection == 78998) {
				cm.dispose();
				cm.openNpc(9900004, "元宝商店");
				
        }
		if (selection == 78999) {
				cm.dispose();
				cm.openNpc(9900004, "元宝材料");
        }
		if (selection == 78997) {
				cm.dispose();
				cm.openNpc(9900004, "无尽强化");
        }
			
		if (selection == 27) {
				cm.dispose();
				cm.openNpc(9050001, 0);

        }
			
			

		if (selection == 29) {
				cm.dispose();
				cm.openNpc(9310073, 0);

        }
		
		if (selection == 30) {//遗迹魔王
				cm.dispose();
				cm.openNpc(9900004, 1788);

        }
		
		if (selection == 31) {
				cm.dispose();
				cm.openNpc(9310032);

        }
		
		if (selection == 32) {//神秘商人
				cm.dispose();
				cm.openNpc(9900001, 0);

        }
		
		if (selection == 33) {//杀怪积分兑换
				cm.dispose();
				cm.openNpc(9900004, 7007);

        }
		
		if (selection == 34) {//主线任务
				cm.dispose();
				cm.openNpc(9900004, 20152);
        }
		
		if (selection == 35) {//赏金任务
				cm.dispose();
				cm.openNpc(9900004, 1237);
        }
		
		if (selection == 36) {//每日杀怪任务
				cm.dispose();
				cm.openNpc(9900004, 1238);
        }
		
		if (selection == 37) {//游戏中心
				cm.dispose();
				cm.openNpc(9330079, 500);
        }
		if (selection == 1012) {//游戏中心
				cm.dispose();
				cm.openNpc(9900004, 1012);
        }
			
		if (selection == 99) {//个人信息
				cm.dispose();
				cm.openNpc(9330079, 100);

        }
		
             
        } else {
			cm.sendOk("该子功能尚未移植到当前服务端，请稍后再试。");
			cm.dispose();
        }
    }
}
//---------------------------------------------------------------------------
var acc = "#fEffect/CharacterEff/1112903/0/0#";//红桃心
var aaa = "#fUI/UIWindow.img/Quest/icon9/0#";//红色右箭头
var zzz = "#fUI/UIWindow.img/Quest/icon8/0#";//蓝色右箭头
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#";//选择道具
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 蓝色箭头 = "#fUI/UIWindow/Quest/icon2/7#";
var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 圆形 = "#fUI/UIWindow/Quest/icon3/6#";
var 美化ne = "#fUI/UIWindow/Quest/icon6/7#";
var 感叹号 = "#fUI/UIWindow/Quest/icon0#";
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 中条猫 ="#fUI/ChatBalloon/37/n#";
var 猫右 =  "#fUI/ChatBalloon/37/ne#";
var 猫左 =  "#fUI/ChatBalloon/37/nw#";
var 右 =    "#fUI/ChatBalloon/37/e#";
var 左 =    "#fUI/ChatBalloon/37/w#";
var 下条猫 ="#fUI/ChatBalloon/37/s#";
var 猫下右 ="#fUI/ChatBalloon/37/se#";
var 猫下左 ="#fUI/ChatBalloon/37/sw#";
var 皇冠白 ="#fUI/GuildMark/Mark/Etc/00009004/16#";
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 草莓 = "#fUI/GuildMark/Mark/Plant/00003000/1#"; // 红色草莓
var 草莓1 = "#fUI/GuildMark/Mark/Plant/00003000/10#"; // 淡蓝色草莓
var 草莓2 = "#fUI/GuildMark/Mark/Plant/00003000/11#"; // 紫色草莓
var 草莓3 = "#fUI/GuildMark/Mark/Plant/00003000/15#"; // 白色草莓
var 草莓4 = "#fUI/GuildMark/Mark/Plant/00003000/3#"; // 黄色草莓
var 草莓5 = "#fUI/GuildMark/Mark/Plant/00003000/8#"; // 绿色草莓
var 小黄星 = "#fItem/Etc/0427/04270001/Icon9/0#";  //
var 彩虹 ="#fEffect/ItemEff/1071085/effect/walk1/2#";
var 大黄星 = "#fItem/Etc/0427/04270001/Icon9/1#";  //
var 小兔 = "#fEffect/CharacterEff/1112960/3/0#";  //邪恶小兔 【小】
var 小水滴 = "#fItem/Etc/0427/04270001/Icon10/5#";  //
var 大水滴 = "#fItem/Etc/0427/04270001/Icon10/4#";  //
var 红爱心 ="#fEffect/CharacterEff/1112905/0/1#";
var 金币图标 = "#fUI/UIWindow.img/QuestIcon/7/0#";
var aaa = "#fUI/UIWindow.img/Quest/icon9/0#";
var zzz = "#fUI/UIWindow.img/Quest/icon8/0#";
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#";
var 花草 ="#fEffect/SetEff/208/effect/walk2/4#";
var 花草1 ="#fEffect/SetEff/208/effect/walk2/3#";