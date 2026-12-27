/* var 美化1 = "#fUI/ChatBalloon.img/pet/120/nw#";//选择道具
var 美化3 = "#fUI/ChatBalloon.img/pet/120/ne#";//选择道具
var 美化2 = "#fUI/ChatBalloon.img/pet/120/n#";//选择道具
var 美化4 = "#fUI/ChatBalloon.img/pet/120/sw#";//选择道具
var 美化5 = "#fUI/ChatBalloon.img/pet/120/se#";//选择道具
var 美化6 = "#fUI/ChatBalloon.img/pet/120/s#";//选择道具
var 美化7 = "#fUI/ChatBalloon.img/156/arrow#";//选择道具 */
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
    if (mode == -1) 
	{
       
        cm.dispose();
    } 
	else 
	{
        if (status >= 0 && mode == 0) 
		{
            cm.sendOk("#b好的,下次再见.");
            cm.dispose();
            return;
        }
        if (mode == 1) 
		{
            status++;
        } else 
		{
            status--;
        }
        if (status == 0) 
		{

			if(cm.getPlayer().getMapId()==180000001)
			{
				cm.dispose();
				cm.openNpc(9900005);
				return;
			}
			
		
        var txt = "\t" + 小黄星 + "#k今日装备限时抽奖展示：#z2040805##i2040805#" + "#k\r\n";
        txt += "[系统公告]:目前卷轴箱抽奖费用降低#r50%#k 截至时间[6.1-6.15]" + "#k\r\n";
        txt += "\r\n#k┏" + 小黄星 + "━━━━━━━━ #b卷轴·抽奖#k ━━━━━━━━" + 小黄星 + "┓#k\r\n\r\n";
        txt += "#L12#" + 小黄星 + "#r[10]连抽#l\t" + "#L11#" + 小黄星 + "#r[5]连抽#l\t" + "#L10#" + 小黄星 + "#r[1]连抽#l\r\n\r\n";
        txt += " #L991#使用[ 抵用 ]抽奖"+ "#l\t\t";
        txt += "#L992#使用[百宝券]抽奖" + "#l\r\n\r\n";
        txt += "#L1#" + 小粉红爱心 + "#b屏蔽物品#l\t";
        txt += "#L2#" + 小粉红爱心 + "#b撤销屏蔽#l\t";
        txt += "#L3#" + 小粉红爱心 + "#b查看奖池#l\r\n\r\n";
       // txt += "#L4#" + 正方箭头 + " #b累计次数奖励#l\t\t\t";
       // txt += "#L5#" + 正方箭头 + " 抽奖次数排行榜#l\r\n";
        txt += "\r\n\r\n#k┗" + 小黄星 + "━━━━━━━━━━━━━━━━━━━━━━" + 小黄星 + "┛#k\r\n\r\n";

		cm.sendSimple(txt);

//------------------------------------------------------------------------

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
					cm.dispose();
					cm.openNpc(3003332, "每日签到");
			}
		}
	}
}
//---------------------------------------------------------------------------

// 1.8号新
var 热点推荐方框 = "#fUI/CashShop.img/CSChar/BtCoordination/mouseOver/0#";
var 大new = "#fUI/CashShop.img/CSEffect/new/3#";
var 小new = "#fUI/CashShop.img/CSEffect/new/0#";
var 大hot = "#fUI/CashShop.img/CSEffect/hot/3#";
var 小hot = "#fUI/CashShop.img/CSEffect/hot/0#";
var 鼠标左键点击 = "#fUI/Basic.img/Cursor/4/1#";
var 加号方形图标 = "#fUI/Basic.img/BtMax/mouseOver/0#";
var 加号方形图标 = "#fUI/Basic.img/BtMax/mouseOver/0#";
var X方形图标 = "#fUI/Basic.img/BtClose/mouseOver/0#";
var X黑白方形图标 = "#fUI/Basic.img/BtClose2/normal/0#";
var 黄色发光圆点 = "#fSkill/MobSkill.img/153/level/1/mob/0#";
var 新年快乐图片 = "#fEffect/ItemEff.img/4300000/0#";
var 圣诞铃铛图片 ="#fEffect/ItemEff.img/1112810/1/1#";
var 蛋糕礼物图片 ="#fEffect/ItemEff.img/1112811/1/0#";
var 围棋方形图标 ="#fUI/ChatBalloon.img/miniroom/Omok#";
var 红色左上 = "#fUI/ChatBalloon/33/nw#";
var 红色右上 = "#fUI/ChatBalloon/33/ne#";
var 红色上中 = "#fUI/ChatBalloon/33/n#";
var 红色下中 = "#fUI/ChatBalloon/33/s#";
var 红色左下 = "#fUI/ChatBalloon/33/sw#";
var 红色右下 = "#fUI/ChatBalloon/33/se#";
var 灰1 ="#fUI/GuildMark.img/Mark/Letter/00005027/15#";
var 灰2 ="#fUI/GuildMark.img/Mark/Letter/00005028/15#";
var 灰3 ="#fUI/GuildMark.img/Mark/Letter/00005029/15#";
var 灰4 ="#fUI/GuildMark.img/Mark/Letter/00005030/15#";
var 灰5 ="#fUI/GuildMark.img/Mark/Letter/00005031/15#";
var 灰6 ="#fUI/GuildMark.img/Mark/Letter/00005032/15#";
var 灰7 ="#fUI/GuildMark.img/Mark/Letter/00005033/15#";
var 灰8 ="#fUI/GuildMark.img/Mark/Letter/00005034/15#";
var 灰9 ="#fUI/GuildMark.img/Mark/Letter/00005035/15#";
var 灰色剑 ="#fUI/GuildMark.img/Mark/Etc/00009003/15#";
var 黄1 ="#fUI/GuildMark.img/Mark/Letter/00005027/3#";
var 黄2 ="#fUI/GuildMark.img/Mark/Letter/00005028/3#";
var 黄3 ="#fUI/GuildMark.img/Mark/Letter/00005029/3#";
var 黄4 ="#fUI/GuildMark.img/Mark/Letter/00005030/3#";
var 黄5 ="#fUI/GuildMark.img/Mark/Letter/00005031/3#";
var 黄6 ="#fUI/GuildMark.img/Mark/Letter/00005032/3#";
var 黄7 ="#fUI/GuildMark.img/Mark/Letter/00005033/3#";
var 黄8 ="#fUI/GuildMark.img/Mark/Letter/00005034/3#";
var 黄9 ="#fUI/GuildMark.img/Mark/Letter/00005035/3#";
var 黄色剑 ="#fUI/GuildMark.img/Mark/Etc/00009003/3#";
var 黄熊左上 = "#fUI/ChatBalloon/20/nw#";
var 黄熊右上 = "#fUI/ChatBalloon/20/ne#";
var 黄熊上中 = "#fUI/ChatBalloon/20/n#";
var 黄熊下中 = "#fUI/ChatBalloon/20/s#";
var 黄熊左下 = "#fUI/ChatBalloon/20/sw#";
var 黄熊右下 = "#fUI/ChatBalloon/20/se#";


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

var 不打勾 = "#fUI/UIWindow.img/PartySearch/check0#"; //不打勾
var 打勾 = "#fUI/UIWindow.img/PartySearch/check1#"; //打钩
var 翅膀 = "#fEffect/SetEff.img/2/effect/4#";
var 幸运草 = "#fEffect/ItemEff.img/1112800/0/2#";
var 向日葵 = "#fEffect/ItemEff.img/1112801/0/2#";
var 小红心 = "#fEffect/ItemEff.img/5110000/0#";
var 大红心 = "#fEffect/ItemEff.img/5110000/1#";
var 爱心 = "#fEffect/CharacterEff/1022223/4/0#";
var 礼包物品 = "#v1302000#";
var add = "#fEffect/CharacterEff/1112903/0/0#"; //红桃心
var aaa = "#fUI/UIWindow.img/Quest/icon9/0#"; //红色右箭头
var zzz = "#fUI/UIWindow.img/Quest/icon8/0#"; //蓝色右箭头
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#"; //选择道具
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 感叹号 = "#fUI/UIWindow/Quest/icon0#";
var 美化new = "#fUI/UIWindow/Quest/icon5/1#";
var 红色箭头 = "#fEffect/CharacterEff/1112908/0/1#"; //彩光3
var ttt1 = "#fEffect/CharacterEff/1062114/1/0#"; //爱心
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 爱心 = "#fEffect/CharacterEff/1022223/4/0#";
var 粉爱心 = "#fItem/Etc/0427/04270005/Icon8/1#"; //
var 菊花 = "#fUI/PredictHarmony/card/19#"; //卡片效果菊花
var 笑 = "#fUI/GuildBBS/GuildBBS/Emoticon/Basic/0#"; //笑脸
var 金枫叶 = "#fMap/MapHelper/weather/maple/2#";
var 红枫叶 = "#fMap/MapHelper/weather/maple/1#";
var 巫女 = "#fMap/MapHelper/weather/witch/0#"; //巫女
var 气球 = "#fMap/MapHelper/weather/balloon/4#"; //气球
var 射箭 = "#fMap/MapHelper/weather/LoveEffect2/4/0#"; //射箭
var 玫瑰 = "#fMap/MapHelper/weather/rose/0#"; //玫瑰花
var 烟花 = "#fMap/MapHelper/weather/squib/squib1/3#"; //烟花
var 大粉红爱心 = "#fItem/Etc/0427/04270001/Icon8/4#"; //
var 小粉红爱心 = "#fItem/Etc/0427/04270001/Icon8/5#"; //
var 小黄星 = "#fItem/Etc/0427/04270001/Icon9/0#"; //
var 大黄星 = "#fItem/Etc/0427/04270001/Icon9/1#"; //
var 小水滴 = "#fItem/Etc/0427/04270001/Icon10/5#"; //
var 大水滴 = "#fItem/Etc/0427/04270001/Icon10/4#"; //
var tz = "#fEffect/CharacterEff/1082565/4/0#"; //粉兔子
var tz1 = "#fEffect/CharacterEff/1082565/0/0#"; //橙兔子
var tz2 = "#fEffect/CharacterEff/1082565/2/0#"; //蓝兔子
var 邪恶小兔 = "#fItem/Etc/0427/04270001/Icon10/5#"; //邪恶小兔 【小】
var 邪恶小兔2 = "#fEffect/CharacterEff/1112960/3/1#"; //邪恶小兔 【大】
var 花草 = "#fEffect/SetEff/208/effect/walk2/4#";
var 花草1 = "#fEffect/SetEff/208/effect/walk2/3#";
var 小花 = "#fMap/MapHelper/weather/birthday/2#";
var 桃花 = "#fMap/MapHelper/weather/rose/4#";
var 银杏叶 = "#fMap/MapHelper/weather/maple/3#";
var 小烟花 = "#fMap/MapHelper/weather/squib/squib4/1#";
var 星星 = "#fMap/MapHelper/weather/witch/3#";
var 熊猫 = "#fUI/ChatBalloon.img/pet/1/nw#";
var 红蓝点1 = "#fEffect/CharacterEff.img/1112901/0/0#";
var status = 0;
var 奖励图标 = "#fUI/UIWindow.img/Quest/reward#";//奖励图标
var 任务描述图标 = "#fUI/UIWindow.img/Quest/summary#";//任务描述图标
var 完成图标 = "#fUI/UIWindow.img/Quest/Tab/enabled/2#";//完成图标
var 红条图标左 = "#fUI/UIWindow.img/Quest/TimeQuest/TimeGage/0#";//红条图标
var 红条图标中 = "#fUI/UIWindow.img/Quest/TimeQuest/TimeGage/2#";//红条图标
var 红条图标右 = "#fUI/UIWindow.img/Quest/TimeQuest/TimeGage/1#";//红条图标
var 星星1 = "#fMap/MapHelper/worldMap/npcPos1/0#";//黄色小球
var 星星2 = "#fMap/MapHelper/worldMap/npcPos3/0#";//蓝色小球
var 星星3 = "#fMap/MapHelper/minimap/arrowright#";//黄色小箭头
var 星星4 = "#fMap/MapHelper/weather/rose/2#";//玫瑰花

var 爱心 = "#fEffect/CharacterEff/1022223/4/0#";
var 礼包物品 = "#v1302000#";
var add = "#fEffect/CharacterEff/1112903/0/0#"; //红桃心
var aaa = "#fUI/UIWindow.img/Quest/icon9/0#"; //红色右箭头
var zzz = "#fUI/UIWindow.img/Quest/icon8/0#"; //蓝色右箭头
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#"; //选择道具
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 感叹号 = "#fUI/UIWindow/Quest/icon0#";
var 美化new = "#fUI/UIWindow/Quest/icon5/1#";
var 红色箭头 = "#fEffect/CharacterEff/1112908/0/1#"; //彩光3
var ttt1 = "#fEffect/CharacterEff/1062114/1/0#"; //爱心
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 爱心 = "#fEffect/CharacterEff/1022223/4/0#";
var 粉爱心 = "#fItem/Etc/0427/04270005/Icon8/1#"; //
var 菊花 = "#fUI/PredictHarmony/card/19#"; //卡片效果菊花
var 笑 = "#fUI/GuildBBS/GuildBBS/Emoticon/Basic/0#"; //笑脸
var 金枫叶 = "#fMap/MapHelper/weather/maple/2#";
var 红枫叶 = "#fMap/MapHelper/weather/maple/1#";
var 巫女 = "#fMap/MapHelper/weather/witch/0#"; //巫女
var 气球 = "#fMap/MapHelper/weather/balloon/4#"; //气球
var 射箭 = "#fMap/MapHelper/weather/LoveEffect2/4/0#"; //射箭
var 玫瑰 = "#fMap/MapHelper/weather/rose/0#"; //玫瑰花
var 烟花 = "#fMap/MapHelper/weather/squib/squib1/3#"; //烟花

var 大粉红爱心 = "#fItem/Etc/0427/04270001/Icon8/4#"; //
var 小粉红爱心 = "#fItem/Etc/0427/04270001/Icon8/5#"; //
var 小黄星 = "#fItem/Etc/0427/04270001/Icon9/0#"; //
var 大黄星 = "#fItem/Etc/0427/04270001/Icon9/1#"; //
var 小水滴 = "#fItem/Etc/0427/04270001/Icon10/5#"; //
var 大水滴 = "#fItem/Etc/0427/04270001/Icon10/4#"; //
var tz = "#fEffect/CharacterEff/1082565/4/0#"; //粉兔子
var tz1 = "#fEffect/CharacterEff/1082565/0/0#"; //橙兔子
var tz2 = "#fEffect/CharacterEff/1082565/2/0#"; //蓝兔子
var 邪恶小兔 = "#fItem/Etc/0427/04270001/Icon10/5#"; //邪恶小兔 【小】
var 邪恶小兔2 = "#fEffect/CharacterEff/1112960/3/1#"; //邪恶小兔 【大】
var 花草 = "#fEffect/SetEff/208/effect/walk2/4#";
var 花草1 = "#fEffect/SetEff/208/effect/walk2/3#";
var 小花 = "#fMap/MapHelper/weather/birthday/2#";
var 桃花 = "#fMap/MapHelper/weather/rose/4#";
var 银杏叶 = "#fMap/MapHelper/weather/maple/3#";
var 小烟花 = "#fMap/MapHelper/weather/squib/squib4/1#";
var 星星 = "#fMap/MapHelper/weather/witch/3#";

var 红色小图片 = "#fUI/UIWindow.img/Item/BtSort/mouseOver/0#";//红色小图片

var 绿点 = "#fUI/UIWindow.img/Item/Grade/0/0#";//
var 蓝点 = "#fUI/UIWindow.img/Item/Grade/1/0#";//
var 紫点 = "#fUI/UIWindow.img/Item/Grade/2/0#";//

var 装备 = "#fUI/UIWindow.img/Item/Tab/enabled/0#";//
var 消耗 = "#fUI/UIWindow.img/Item/Tab/enabled/1#";//
var 其他 = "#fUI/UIWindow.img/Item/Tab/enabled/2#";//
var 设置 = "#fUI/UIWindow.img/Item/Tab/enabled/3#";//
var 特殊 = "#fUI/UIWindow.img/Item/Tab/enabled/4#";//
var 全部 = "#fUI/UIWindow.img/Shop/TabBuy/enabled/0#";//

var 小蘑菇头 = "#fUI/Gateway.img/WorldSelect/icon/0#";//
var 红色小按钮 = "#fUI/Gateway.img/WorldSelect/BtDot/mouseOver/0#";//

var 确定按钮 = "#fUI/Initials.img/Basic/BtOK/normal/0#";//
var 取消按钮 = "#fUI/Initials.img/Basic/BtCancel/normal/0#";//

var 充值按钮 = "#fUI/ITC.img/BtCharge/normal/0#";//
var 充值按钮2 = "#fUI/UIWindow.img/Shop/BtRecharge/mouseOver/0#";//
var 搜索按钮 = "#fUI/ITC.img/BtSearch/mouseOver/0#";//
var 搜索按钮2 = "#fUI/UIWindow.img/ExceptionItemSearch/BtSearch/mouseOver/0#";//
var 搜索按钮3 = "#fUI/UIWindow.img/NewYearsCard/BtSearch/mouseOver/0#";//
var 申请卖出按钮 = "#fUI/ITC.img/Buy/BtSell/mouseOver/0#";//
var 购买按钮 = "#fUI/ITC.img/MyPage/BtBuy/mouseOver/0#";//

var 打开按钮 = "#fUI/UIWindow.img/CashGachapon/BtOpen/mouseOver/0#";//
var 聊天小图标 = "#fUI/UIWindow.img/CashTradingRoom/icon1#";//聊天小图标

var 左小括号 = "#fUI/UIWindow.img/createCygnus/BtLeft/mouseOver/0#";//
var 右小括号 = "#fUI/UIWindow.img/createCygnus/BtRight/mouseOver/0#";//

var 黑条中 = "#fUI/UIWindow.img/EnergyBar/c#";//
var 黑条右 = "#fUI/UIWindow.img/EnergyBar/e#";//
var 黑条左 = "#fUI/UIWindow.img/EnergyBar/w#";//

var 蓝条 = "#fUI/UIWindow.img/EnergyBar/effect/0#";//
var 蓝条2 = "#fUI/UIWindow.img/Maker/GaugeBar/bar#";//

var 成长鱼1 = "#fUI/UIWindow.img/fishing/default/1#";//
var 成长鱼2 = "#fUI/UIWindow.img/fishing/default/2#";//
var 成长鱼3 = "#fUI/UIWindow.img/fishing/default/3#";//
var 成长鱼4 = "#fUI/UIWindow.img/fishing/default/4#";//
var 成长鱼5 = "#fUI/UIWindow.img/fishing/default/5#";//
var 成长鱼6 = "#fUI/UIWindow.img/fishing/default/6#";//
var 成长鱼7 = "#fUI/UIWindow.img/fishing/default/7#";//

var 返回按钮 = "#fUI/UIWindow.img/itemSearch/BtBack/mouseOver/0#";//
var GO按钮 = "#fUI/UIWindow.img/itemSearch/BtGo/mouseOver/0#";//
var 制作按钮 = "#fUI/UIWindow.img/Maker/BtStart/mouseOver/0#";//

var 物品购买按钮 = "#fUI/UIWindow.img/MaplepointShop/BtBuy/mouseOver/0#";//
var 移动按钮 = "#fUI/UIWindow.img/Teleport/BtMove/mouseOver/0#";//

var 开始按钮 = "#fUI/UIWindow.img/Minigame/Common/btStart/mouseOver/0#";//
var 失败图标 = "#fUI/UIWindow.img/Minigame/Common/lose#";//
var 胜利图标 = "#fUI/UIWindow.img/Minigame/Common/win#";//
var 平局图标 = "#fUI/UIWindow.img/Minigame/Common/draw#";//

var 黄卡牌图标 = "#fUI/UIWindow.img/Minigame/MemoryGame/card/back0#";//
var 绿卡牌图标 = "#fUI/UIWindow.img/Minigame/MemoryGame/card/back1#";//
var 蓝卡牌图标 = "#fUI/UIWindow.img/Minigame/MemoryGame/card/back2#";//

var 卡通图标花蘑菇 = "#fUI/UIWindow.img/Minigame/Omok/stone/0/black/0#";//
var 卡通图标绿水灵 = "#fUI/UIWindow.img/Minigame/Omok/stone/0/white/0#";//
var 卡通图标触须怪 = "#fUI/UIWindow.img/Minigame/Omok/stone/1/black/0#";//
var 卡通图标漂漂猪 = "#fUI/UIWindow.img/Minigame/Omok/stone/2/black/0#";//
var 卡通图标粉红熊 = "#fUI/UIWindow.img/Minigame/Omok/stone/6/black/1#";//
var 卡通图标泡泡鱼 = "#fUI/UIWindow.img/Minigame/Omok/stone/6/white/0#";//
var 卡通图标小蜘蛛 = "#fUI/UIWindow.img/Minigame/Omok/stone/7/black/0#";//
var 卡通图标黑色熊 = "#fUI/UIWindow.img/Minigame/Omok/stone/9/white/1#";//

var 绿条小 = "#fUI/UIWindow.img/MobGage/Gage/4/0#";//
var 红条小 = "#fUI/UIWindow.img/MobGage/Gage/1/0#";//
var 蓝条小 = "#fUI/UIWindow.img/MobGage/Gage/2/0#";//
var 黑条小 = "#fUI/UIWindow.img/MobGage/Gage/5/0#";//
var 青条小 = "#fUI/UIWindow.img/MobGage/Gage/6/0#";//
var 紫条小 = "#fUI/UIWindow.img/MobGage/Gage/7/0#";//

var btnOk = "#fUI/UIWindow/Channel/ch/0#";
var btnOk_disabled = "#fUI/UIWindow/Channel/ch/0#";
var startIcon = "#fUI/UIWindow/Channel/ch/0#";
var 空白 = "#fUI/UIWindow.img/Skill/CoolTime/15#";
var 彩框 = "#fUI/UIWindow.img/Item/activeExpChairIcon#";
var 红框 = "#fUI/UIWindow.img/Title/icon2/0#";
var 主框 = "#fUI/UIWindow.img/Item/bossPetIcon#";
var 副框 = "#fUI/UIWindow.img/Item/activeIcon#";
var 金色箭头右图标 = "#fUI/UIWindow/UserList/Guild/GuildRank/BtRight/pressed/0#";
var 金色箭头左图标 = "#fUI/UIWindow/UserList/Guild/GuildRank/BtLeft/pressed/0#";
var 银色箭头右图标 = "#fUI/UIWindow/UserList/Guild/GuildRank/BtRight/disabled/0#";
var 银色箭头左图标 = "#fUI/UIWindow/UserList/Guild/GuildRank/BtLeft/disabled/0#";
var 排列1 = "#fUI/UIWindow/Channel/ch/0#";
var 排列2 = "#fUI/UIWindow/Channel/ch/1#";
var 排列3 = "#fUI/UIWindow/Channel/ch/2#";
var 排列4 = "#fUI/UIWindow/Channel/ch/3#";
var 排列5 = "#fUI/UIWindow/Channel/ch/4#";
var 排列6 = "#fUI/UIWindow/Channel/ch/5#";
var 排列7 = "#fUI/UIWindow/Channel/ch/6#";
var 排列8 = "#fUI/UIWindow/Channel/ch/7#";
var 排列9 = "#fUI/UIWindow/Channel/ch/8#";
var 排列10 = "#fUI/UIWindow/Channel/ch/9#";

var 翅膀 = "#fEffect/SetEff.img/2/effect/4#";
var 幸运草 = "#fEffect/ItemEff.img/1112800/0/2#";
var 向日葵 = "#fEffect/ItemEff.img/1112801/0/2#";
var 小红心 = "#fEffect/ItemEff.img/5110000/0#";
var 大红心 = "#fEffect/ItemEff.img/5110000/1#";
var 金币 = "#fUI/UIWindow.img/QuestIcon/7/0#";
var 物品购买 = "#fUI/UIWindow.img/MaplepointShop/BtBuy/mouseOver/0#";
var 装备1 = "#fUI/UIWindow.img/MaplepointShop/Tab/enabled/0#";
var 数字1 = "#fUI/UIWindow.img/Megaphone/Num/1#";
var 数字2 = "#fUI/UIWindow.img/Megaphone/Num/2#";
var 数字3 = "#fUI/UIWindow.img/Megaphone/Num/3#";
var 数字4 = "#fUI/UIWindow.img/Megaphone/Num/4#";
var 数字5 = "#fUI/UIWindow.img/Megaphone/Num/5#";
var 数字6 = "#fUI/UIWindow.img/Megaphone/Num/6#";
var 数字7 = "#fUI/UIWindow.img/Megaphone/Num/7#";
var 数字8 = "#fUI/UIWindow.img/Megaphone/Num/8#";
var 数字9 = "#fUI/UIWindow.img/Megaphone/Num/9#";
var 开始 = "#fUI/UIWindow.img/PvP/btStart/mouseOver/0#";
var 敏捷 = "#fUI/UIWindow.img/ToolTip/Equip/Cannot/reqDEX#";
var 智力 = "#fUI/UIWindow.img/ToolTip/Equip/Cannot/reqINT#";
var 运气 = "#fUI/UIWindow.img/ToolTip/Equip/Cannot/reqLUK#";
var 力量 = "#fUI/UIWindow.img/ToolTip/Equip/Cannot/reqSTR#";
var 等级 = "#fUI/UIWindow.img/ToolTip/Equip/Cannot/reqLEV#";
var 接受 = "#fUI/UIWindow.img/UserList/Guild/Make/BtAgree/disabled/0#";
var 奖励 = "#fUI/UIWindow.img/QuestIcon/4/0#";
var 简述 = "#fUI/UIWindow.img/Quest/summary#";
var 任务提示 = "#fUI/UIWindow.img/Quest/BtAlert/mouseOver/0#";