var 正在进行中 = "#fUI/UIWindow/Quest/Tab/enabled/1#";
var 完成 = "#fUI/UIWindow/Quest/Tab/enabled/2#";
var 正在进行中蓝 = "#fUI/UIWindow/MonsterCarnival/icon1#";
var 完成红 = "#fUI/UIWindow/MonsterCarnival/icon0#";
var 爱心 = "#fEffect/CharacterEff/1022223/4/0#";
var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 正方形 = "#fUI/UIWindow/Quest/icon3/6#";
var 蓝色箭头 = "#fUI/UIWindow/Quest/icon2/7#";
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 正在进行中 = "#fUI/UIWindow/Quest/Tab/enabled/1#";
var 完成 = "#fUI/UIWindow/Quest/Tab/enabled/2#";
var 正在进行中蓝 = "#fUI/UIWindow/MonsterCarnival/icon1#";
var 完成红 = "#fUI/UIWindow/MonsterCarnival/icon0#";
var 大心 = "#fEffect/CharacterEff/1051295/0/0#";
var 皇冠白 = "#fEffect/CharacterEff/1003252/0/0#";
var 小雪花 = "#fEffect/CharacterEff/1003393/0/0#";
var 音符 = "#fEffect/CharacterEff/1032063/0/0#";
var 感叹号 = "#fUI/UIWindow/Quest/icon0#";
var 感叹号 = "#fUI/UIWindow/Quest/icon0#";
var 皇冠白 ="#fUI/GuildMark/Mark/Etc/00009004/16#";;
var 香水 ="#fUI/GuildMark/Mark/Pattern/00004008/15#";
var 中条白 ="#fUI/Basic/HScr7/disabled/base#";
var 中条蓝 ="#fUI/ChatBalloon/tutorial/w#";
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
var 中条猫 ="#fUI/ChatBalloon/169/n#";
var 猫右 =  "#fUI/ChatBalloon/169/ne#";
var 猫左 =  "#fUI/ChatBalloon/169/nw#";
var 右 =    "#fUI/ChatBalloon/169/e#";
var 左 =    "#fUI/ChatBalloon/169/w#";
  
var 下条猫 ="#fUI/ChatBalloon/169/s#";
var 猫下右 ="#fUI/ChatBalloon/169/se#";
var 猫下左 ="#fUI/ChatBalloon/169/sw#";
var 邪恶小兔2 = "#fEffect/CharacterEff/1112960/3/1#";  //邪恶小兔 【大】

var status = 0;
var suiji;
//var suiji2;
var wpid = Array(
  2043003,//单手剑攻击卷轴(必成)
  2044003,//双手剑攻击卷轴(必成)
  2044303,//枪攻击攻击卷轴(必成)
  2044403,//矛攻击攻击卷轴(必成)
  2044503,//弓攻击攻击卷轴(必成)
  2044603,//弩攻击必成卷
  2043703,//短杖攻击必成卷
  2043803,//长杖攻击诅轴(必成)
  2043303,//短剑攻击必成卷
  2044703,//拳套攻击诅轴(必成)
  2044908,//短枪攻击卷轴(必成)
  2044815,//指节攻击必成卷 
  2040807,//手套攻击卷轴(必成)
  2040506,//全身铠甲敏捷卷轴(必成)
  2040710,//鞋子跳跃卷轴(必成)
  4011007,//星石
  4021009,//月石
  4011008,//锂(矿石)
  4000463,//国庆纪念币
  2022428,//材料箱子
  2614000);//破攻石头一万
//cm.gainItem(wpid[suiji],1);
//cm.gainItem(wpid[suiji2],1);

function start() {
    status = -1;

    action(1, 0, 0);
}
function action(mode, type, selection) {
    if (mode == -1) {
        cm.dispose();
    }
    else {
        if (status >= 0 && mode == 0) {

            cm.sendOk("感谢你的光临！");
            cm.dispose();
            return;
        }
        if (mode == 1) {
            status++;
        }
        else {
            status--;
        }
        if (status == 0) 
		{
            var tex2 = "";
            var text = "";
            for (i = 0; i < 10; i++) 
			{
                text += "";
            }
            text += "          #K"+音符+" #r#e[中级] 略展身手 #n"+音符+"#k\r\n           #d每次完成任务将获得经验/金币/点券奖励\r\n               完成所有任务将获得终极奖励\r\n\r\n"
			
			//判断任务状态
			if(cm.getPlayer().getPrizeLog("中级主线任务1") == 0)
			{
				text += "#r#L1#"+黄1+"  #b进行一次装备鉴定#l\r\n";
			}
			else
			{
				text += "#r#L1#"+黄1+"  #b进行一次装备鉴定 #r[已完成]#l\r\n";
			}
			if(cm.getPlayer().getPrizeLog("中级主线任务2") == 0)
			{
				text += "#r#L2#"+黄2+"  #b进行一次装备分解#l\r\n";
			}
			else
			{
				text += "#r#L2#"+黄2+"  #b进行一次装备分解 #r[已完成]#l\r\n";
			}
			if(cm.getPlayer().getPrizeLog("中级主线任务3") == 0)
			{
				text += "#r#L3#"+黄3+"  #b在卡片系统中收集完第一阶段的怪物卡片#l\r\n"//3
			}
			else
			{
				text += "#r#L3#"+黄3+"  #b在卡片系统中收集完第一阶段的怪物卡片 #r[已完成]#l\r\n"//3
			}
			if(cm.getPlayer().getPrizeLog("初级主线任务4") == 0)
			{
				text += "#r#L4#"+黄4+"  #b完成每日签到#l\r\n"//3
			}
			else
			{
				text += "#r#L4#"+黄4+"  #b完成每日签到 #r[已完成]#l\r\n"//3
			}
			if(cm.getPlayer().getPrizeLog("初级主线任务5") == 0)
			{
				text += "#r#L5#"+黄5+"  #b完成每日大金猪副本#l\r\n"//3
			}
			else
			{
				text += "#r#L5#"+黄5+"  #b完成每日大金猪副本 #r[已完成]#l\r\n"//3
			}
			if(cm.getPlayer().getPrizeLog("初级主线任务6") == 0)
			{
				text += "#r#L6#"+黄6+"  #b等级达到120级，并完成4转#l\r\n"//3
			}
			else
			{
				text += "#r#L6#"+黄6+"  #b等级达到120级，并完成4转 #r[已完成]#l\r\n"//3
			}
			if(cm.getPlayer().getPrizeLog("初级主线任务7") == 0)
			{
				text += "#r#L7#"+黄7+"  #b进行日常打野，击败红蜗牛王和巨居蟹王#l\r\n"//3
			}
			else
			{
				text += "#r#L7#"+黄7+"  #b进行日常打野，击败红蜗牛王和巨居蟹王 #r[已完成]#l\r\n"//3
			}
			if(cm.getPlayer().getPrizeLog("初级主线任务8") == 0)
			{
				text += "#r#L8#"+黄8+"  #b领取一次每日礼包#l\r\n"//3
			}
			else
			{
				text += "#r#L8#"+黄8+"  #b领取一次每日礼包 #r[已完成]#l\r\n"//3
			}
			if(cm.getPlayer().getPrizeLog("初级主线任务9") == 0)
			{
				text += "#r#L9#"+黄9+"  #b前往抽奖大厅，使用金币进行一次抽奖#l\r\n\r\n"//3
			}
			else
			{
				text += "#r#L9#"+黄9+"  #b前往抽奖大厅，使用金币进行一次抽奖 #r[已完成]#l\r\n\r\n"//3
			}
			
			text += "#L10#"+红色箭头+" #b我已完成全部任务，领取中级主线奖励\r\n"
            cm.sendSimple(text);
			
			
		} 
		
		else if (cm.getInventory(1).isFull(2)){//判断第一个也就是装备栏的装备栏是否有一个空格
			cm.sendOk("#b装备栏空间不足3格.");	
			cm.dispose();		
		} else if (cm.getInventory(2).isFull(2)){//判断第二个也就是消耗栏的装备栏是否有一个空格	
			cm.sendOk("#b消耗栏空间不足3格.");	
			cm.dispose();	
		} else if (cm.getInventory(3).isFull(2)){//判断第三个也就是设置栏的装备栏是否有一个空格	
			cm.sendOk("#b设置栏空间不足3格.");	
			cm.dispose();
		} else if (cm.getInventory(4).isFull(2)){//判断第四个也就是其它栏的装备栏是否有一个空格
			cm.sendOk("#b其它栏空间不足3格.");	
			cm.dispose();
		} 
		else if (selection == 1) 
		{
			if(cm.getPlayer().getPrizeLog("中级主线任务1") == 0)
			{
				if (cm.getBossLog("每日装备鉴定次数") != 0)
				{
					cm.gainExp(100000);//个人给经验
					cm.gainMeso(1000000); //加减金币
					cm.gainNX(1000);//点卷
					cm.getPlayer().setPrizeLog("中级主线任务1");
					cm.sendOk("恭喜你完成任务！请继续下一个主线任务");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你还没有进行装备鉴定\r\n请在[拍卖-强化中心-装备鉴定]操作"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个任务了"); 
				cm.dispose();
			}
		} 
		else if (selection == 2) 
		{
			if(cm.getPlayer().getPrizeLog("中级主线任务2") == 0)
			{
				if (cm.getBossLog("每日分解次数") != 0)
				{
					cm.gainExp(200000);//个人给经验
					cm.gainMeso(1000000); //加减金币
					cm.gainNX(2000);//点卷
					cm.getPlayer().setPrizeLog("中级主线任务2");
					cm.sendOk("恭喜你完成任务！请继续下一个主线任务");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你还没有进行过分解\r\n请在[拍卖-分解系统]操作"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个任务了"); 
				cm.dispose();
			}
		}
		else if (selection == 3) 
		{
			if(cm.getPlayer().getPrizeLog("中级主线任务3") == 0)
			{
				if (cm.getPlayer().getOneTimeLog("怪物卡片X") >= 1)
				{
					cm.gainExp(200000);//个人给经验
					cm.gainMeso(1000000); //加减金币
					cm.gainNX(3000);//点卷
					cm.getPlayer().setPrizeLog("中级主线任务3");
					cm.sendOk("恭喜你完成任务！请继续下一个主线任务");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你还没完成任务呢\r\n请在[拍卖-卡片系统]中完成"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个任务了"); 
				cm.dispose();
			}
		}
		else if (selection == 4) 
		{
			if(cm.getPlayer().getPrizeLog("初级主线任务4") == 0)
			{
				if (cm.getPlayer().getBossLog("普通签到") != 0 )
				{
					cm.gainExp(20000);//个人给经验
					cm.gainMeso(1000000); //加减金币
					cm.gainNX(3000);//点卷
					cm.getPlayer().setPrizeLog("初级主线任务4");
					cm.sendOk("恭喜你完成任务！请继续下一个主线任务");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你还没有进行每日签到啊\r\n请在[拍卖-日常中心]进行签到"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个任务了"); 
				cm.dispose();
			}
		}
		else if (selection == 5) 
		{
			if(cm.getPlayer().getPrizeLog("初级主线任务5") == 0)
			{
				if (cm.getPlayer().getBossLog("每日大金猪") != 0)
				{
					cm.gainExp(20000);//个人给经验
					cm.gainMeso(1000000); //加减金币
					cm.gainNX(3000);//点卷
					cm.getPlayer().setPrizeLog("初级主线任务5");
					cm.sendOk("恭喜你完成任务！请继续下一个主线任务");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你还没有完成每日大金猪副本\r\n请在[拍卖-日常中心]进入"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个任务了"); 
				cm.dispose();
			}
		}
		else if (selection == 6) 
		{
			if(cm.getPlayer().getPrizeLog("初级主线任务6") == 0)
			{
				if (cm.getPlayer().getLevel() >= 120)
				{
					cm.gainExp(20000);//个人给经验
					cm.gainMeso(1000000); //加减金币
					cm.gainNX(3000);//点卷
					cm.getPlayer().setPrizeLog("初级主线任务6");
					cm.sendOk("恭喜你完成任务！请继续下一个主线任务");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你还没有达到120级，快去升级把"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个任务了"); 
				cm.dispose();
			}
		}
		else if (selection == 7) 
		{
			if(cm.getPlayer().getPrizeLog("初级主线任务7") == 0)
			{
				if (cm.getPlayer().getBossLog("每日击杀红蜗牛王") != 0 && cm.getPlayer().getBossLog("每日击杀巨居蟹王") != 0)
				{
					cm.gainExp(20000);//个人给经验
					cm.gainMeso(1000000); //加减金币
					cm.gainNX(3000);//点卷
					cm.getPlayer().setPrizeLog("初级主线任务7");
					cm.sendOk("恭喜你完成任务！请继续下一个主线任务");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "没有击杀红蜗牛王或者巨居蟹王\r\n请在[拍卖-日常中心-日常打野]传送"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个任务了"); 
				cm.dispose();
			}
		}
		else if (selection == 8) 
		{
			if(cm.getPlayer().getPrizeLog("初级主线任务8") == 0)
			{
				if (cm.getPlayer().getBossLog("普通每日礼包") != 0)
				{
					cm.gainExp(20000);//个人给经验
					cm.gainMeso(1000000); //加减金币
					cm.gainNX(3000);//点卷
					cm.getPlayer().setPrizeLog("初级主线任务8");
					cm.sendOk("恭喜你完成任务！请继续下一个主线任务");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你还没有领取每日礼包\r\n在[拍卖-日常中心-每日礼包]"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个任务了"); 
				cm.dispose();
			}
		}
		else if (selection == 9) 
		{
			if(cm.getPlayer().getPrizeLog("初级主线任务9") == 0)
			{
				if (cm.getPlayer().getBossLog("金币抽奖次数") != 0)
				{
					cm.gainExp(20000);//个人给经验
					cm.gainMeso(1000000); //加减金币
					cm.gainNX(3000);//点卷
					cm.getPlayer().setPrizeLog("初级主线任务9");
					cm.sendOk("恭喜你完成任务！请继续下一个主线任务");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "没有进行金币抽奖啊\r\n请在[拍卖-抽奖大厅-金币抽奖]进行"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个任务了"); 
				cm.dispose();
			}
		}
		else if (selection == 10) 
		{
			if(cm.getPlayer().getPrizeLog("初级主线任务30") == 0)
			{
				if (cm.getPlayer().getPrizeLog("中级主线任务1") !=0 && cm.getPlayer().getPrizeLog("中级主线任务2") !=0 && cm.getPlayer().getPrizeLog("中级主线任务3") !=0&& cm.getPlayer().getPrizeLog("初级主线任务5") !=0&& cm.getPlayer().getPrizeLog("初级主线任务7") !=0)
				{
					cm.gainExp(200000);//个人给经验
					cm.gainMeso(100000000); //加减金币
					cm.gainNX(30000);//点卷
					cm.gainItem(1114000,50,50,50,50,25,25,50,50,50,50,50,50,50,50,0);//
					cm.gainItem(4251202,100);//
					cm.getPlayer().setPrizeLog("初级主线任务30");
					cm.sendOk("恭喜你完成本阶段所有任务！\r\n获得全属性50戒指一枚");
					cm.dispose();
				}
				else
				{
					cm.playerMessage(1, "你还没有完成这个页面的所有任务！"); 
					cm.dispose();
				}
			}
			else
			{
				cm.playerMessage(1, "你已经完成这个阶段的所有任务了"); 
				cm.dispose();
			}
		}
    }
}