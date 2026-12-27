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

var 正方箭头 = "#fUI/Basic/BtHide3/mouseOver/0#";
var 中条猫 ="#fUI/ChatBalloon/37/n#";
var 彩虹 ="#fEffect/ItemEff/1071085/effect/walk1/2#";

var 国王名称="QQ782772124";
var 军衔名称=[
"无军衔",//1
"无品级 - 杂役",//1
"无品级 - 士兵",//2
"无品级 - 百长",//3
"正九品 - 外委把总",//4
"正八品 - 外委千总",//5
"正七品 - 把总",//6
"正六品 - 门千总",//7
"正五品 - 千户",//8
"正四品 - 佐领",//9
"正三品 - 参将",//10
"从二品 - 副将",//11
"正二品 - 副都统",//12
"从一品 - 都统",//13
"从一品 - 提督",//14
"正一品 - 大将军",//15
"正一品 - 骠骑大将军",//16
"正一品 - 三军大统帅"//17
];


function start() 
{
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
			
				var add = "    \t\t      #v4001027##e#d 军衔系统 #v4001027##k#n  #r  #b#k#n\r\r\n";
				add += "               #d当前军衔：#b"+军衔名称[军衔判断()]+"\r\n";
				add += "               #d当前国王：#b"+国王名称+"\r\n";
				add += ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
				add += "\r\n"
				add += "#L1##d"+正方箭头+" #b升级军衔#l\r\n"; 
				add += "#L2##d"+正方箭头+" #b捐献物资#l\r\n";
				add += "#L4##d"+正方箭头+" #b军衔任务#l\r\n";
				add += "#L3##d"+正方箭头+" #b领取每日军饷#l\r\n\r\n\r\n";
				add += ""+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";			 	
				cm.sendSimple(add);

        }
		else if (status == 1) 
		{
			if (selection == 1) 
			{
					cm.dispose();
					cm.sendOk("暂不开放");
			}
			if (selection == 2) 
			{
					cm.dispose();
					cm.sendOk("暂不开放");
			}
			if (selection == 3) 
			{
					cm.dispose();
					cm.sendOk("暂不开放");
			}
			if (selection == 4) 
			{
					cm.dispose();
					cm.sendOk("暂不开放");
			}
		}
	}
}

function 军衔判断()
{
	var 标识;
	if(cm.getPlayer().getPrizeLog("正一品 - 三军大统帅"))
	{
		标识 = 17;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("正一品 - 骠骑大将军"))
	{
		标识 = 16;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("正一品 - 大将军"))
	{
		标识 = 15;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("从一品 - 提督"))
	{
		标识 = 14;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("从一品 - 都统"))
	{
		标识 = 13;
		return 标识;
	}
		else if(cm.getPlayer().getPrizeLog("正二品 - 副都统"))
	{
		标识 = 12;
		return 标识;
	}
		else if(cm.getPlayer().getPrizeLog("从二品 - 副将"))
	{
		标识 = 11;
		return 标识;
	}
		else if(cm.getPlayer().getPrizeLog("正三品 - 参将"))
	{
		标识 = 10;
		return 标识;
	}
		else if(cm.getPlayer().getPrizeLog("正四品 - 佐领"))
	{
		标识 = 9;
		return 标识;
	}
		else if(cm.getPlayer().getPrizeLog("正五品 - 千户"))
	{
		标识 = 8;
		return 标识;
	}
		else if(cm.getPlayer().getPrizeLog("正五品 - 千户"))
	{
		标识 = 8;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("正六品 - 门千总"))
	{
		标识 = 7;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("正七品 - 把总"))
	{
		标识 = 6;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("正八品 - 外委千总"))
	{
		标识 = 5;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("正九品 - 外委把总"))
	{
		标识 = 4;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("无品级 - 百长"))
	{
		标识 = 3;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("无品级 - 士兵"))
	{
		标识 = 2;
		return 标识;
	}
	else if(cm.getPlayer().getPrizeLog("无品级 - 杂役"))
	{
		标识 = 1;
		return 标识;
	}
	else
	{
		标识 = 0;
		return 标识;
	}
}