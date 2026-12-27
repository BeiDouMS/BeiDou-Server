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

var 小黄星 = "#fItem/Etc/0427/04270001/Icon9/0#";
var head = "1\r\n";
var icon = "2";
var 固定礼包1 = "QQ群15156967";
var 充值100元 = "GMCZ100RMB";
var 固定礼包3 = "GMCZ100RMB";
var 固定礼包4 = "0";
var status = -1;

function start() {
    action(1, 0, 0);
}

function action(mode, type, selection) {
	if (mode == 1) {
		status++;
	} else {
		if (status >= 0) {
			cm.dispose();
			return;
		}
		status--;
	}
          if (status == 0) {
			var text = "\r\n"
				text += "";
				text += "    "+边框上拐角左+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+兔子头+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上+边框上拐角右+"\r\n";
				text += "   \t\t              #e#d CDK系统 #k#n #r #b#k#n\r\r\n";
                text += "                 #dCDK可以通过#rQQ群#d内获取 \r\n             GM会在群内不定期的发放一些CDK\r\n\r\n"
				text+= "    "+边框下拐角左+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下+边框下拐角右+"\r\n";
				text += "     \r\n\r\n\r\n"
				text +="#b请在下面输入您的CDK并点击确认\r\n"
			cm.sendGetText(text);
	} //https://qm.qq.com/cgi-bin/qm/qr?k=S1FjaVrs25a0o88dEClpkbVUz6_V34Nq&jump_from=webapi&authKey=hQBWCIkSz/eMLf6b9k3M4D3BHrAWaiJB5CkqQtTs53jRiQ/SQ7wdLW/IQSah07VJ
	else if (status == 1) 
	{
		fee = cm.getText();
		//selection == daan || 
		if (fee == 固定礼包1) 
		{
			if(cm.getPlayer().getPrizeLog("固定礼包1") <= 0)
			{
				cm.gainMeso(1000000);
				cm.gainItem(2340000,1);
				cm.gainItem(2049100,1);
				cm.gainItem(4021010,1);
				cm.gainNX(5000);//点券 4031341
				cm.getPlayer().setPrizeLog("固定礼包1");//替换成每日log类型即可
				cm.sendOk("#r领取成功! 更多CDK请关注QQ群!");
				cm.dispose();
			}
			else
			{
				cm.playerMessage(1,"这个礼包码你已经领过了，每人只能领取一次！");
				cm.dispose();
			}
		}
		else if(fee == 充值100元)
		{
			
			if(cm.getPlayer().getPrizeLog("充值100元1") <= 0)
			{
				cm.setmoneyb(1000);
				cm.getPlayer().setPrizeLog("充值100元");
				cm.changeMusic("BgmEventEU.img/Anniv1"); 
				cm.给指定地图发公告(cm.当前地图ID(),"【氪金中心】 恭喜玩家"+cm.getPlayer().getName()+"充值100元!",5120005);
				cm.dispose();
			}
			else
			{
				cm.playerMessage(1,"这个礼包码你已经领过了，每人只能领取一次！");
				cm.dispose();
			}
		}
		else 
		{
			cm.playerMessage(1, "没有这个CDK! \r\n或者你没有权限领取这个礼包"); 
			cm.dispose();
		}
	}
}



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
var 标题右 = "#fUI/ChatBalloon/119/se#";
var 标题左 = "#fUI/ChatBalloon/119/sw#";
var 边框上拐角左 = "#fUI/ChatBalloon/122/nw#";
var 边框上拐角右 = "#fUI/ChatBalloon/122/ne#";
var 边框上 = "#fUI/ChatBalloon/122/n#";
var 边框下拐角左 = "#fUI/ChatBalloon/122/sw#";
var 边框下拐角右 = "#fUI/ChatBalloon/122/se#";
var 边框下 = "#fUI/ChatBalloon/122/s#";
var 兔子头 = "#fUI/ChatBalloon/122/head#";
var 小金币 = "#fUI/UIWindow.img/Item/BtCoin/normal/0#";
var 点券图标 = "#fUI/CashShop/CashItem/0#";