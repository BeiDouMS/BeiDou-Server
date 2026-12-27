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

var 点卷图标 = "#fUI/CashShop/CashItem/0#";
var 消费元宝=0;
var MaxLevel=0;
var newskillId=Array( 
12101002,
12101006,
12111003,
11001002,
12111006,
13111000,
11111004,
11101004,
14111005,
14111006,
0
);

function start() {
    status = -1;

    action(1, 0, 0);
}


function action(mode, type, selection) {
    if (status == 0 && mode == 0) {
        cm.dispose();
        return;
    }
    if (mode == 1) {
        status++;
    } else {
        status--;
    }
        if(status==0)
		{

				text="";
				text +=  "    \t"+彩虹+"  #e#d 神 技 学 习 #k#n  #r  "+彩虹+"#b#k#n\r\r\n";
				text += "#d在这里，你可以消耗一些元宝学到各职业的神技#k\r\n"
				
				text+="#r点击学习好技能，即可在键盘设定F12键拿取技能使用！#k\r\n"
				text+="#r"+点卷图标+"当前元宝："+cm.getmoneyb()+"  #k\r\n"
				for(i=0;i<newskillId.length;i++)//
				{
				if(newskillId[i]!=0){	
		        text+=" #L"+newskillId[i]+"##s"+newskillId[i]+"#  [#r学习#k] 当前等级:"+cm.getPlayer().getSkillLevel(newskillId[i])+" - 最高等级:"+cm.getPlayer().getMasterLevel(newskillId[i])+"#l \r\n"
				}
				}
				cm.sendSimple(text);
			
	    }
		else if(status ==1)
		{
		  
	        var jobid=cm.getPlayer().getJob();
			
			
			if(selection>10000){
				var getLevelskill=0;
				var nowSkilLevel=cm.getPlayer().getSkillLevel(selection);
				var MaxLevel=cm.getPlayer().getMasterLevel(selection);
				var palyerid=cm.getPlayer().getId();
				
				if(nowSkilLevel==MaxLevel&&nowSkilLevel!=0){
					
					cm.新键盘上技能(palyerid,88,1,selection,nowSkilLevel);
					cm.sendOk("该技能已经学满了!");
					cm.dispose();
				    return;
					}
					
					if(nowSkilLevel+10>MaxLevel&&MaxLevel!=0){
						getLevelskill=MaxLevel;
						
					}else{
						getLevelskill=nowSkilLevel+10;
					}
					if(MaxLevel!=0){
					消费元宝 =消费元宝/2;//第二次起,消费半价
					}
					
					if(cm.getmoneyb() >= 消费元宝){
						
					cm.setmoneyb(-消费元宝);
					MaxLevel=cm.getPlayer().getMasterLevel(selection);
					
					text="";
					
					cm.新键盘上技能(palyerid,88,1,selection,nowSkilLevel+20);
					text+="成功学习#s"+selection+"##q"+selection+"#  Max："+MaxLevel
					cm.sendOk(text);
					cm.dispose();
					return;
					}
					else
					{
						cm.sendOk("元宝不足无法学习该技能！");
						oversend();
					}
				
			}
		}
	
}

function oversend()
{
	cm.dispose();
	return;
}
var 彩虹 ="#fEffect/ItemEff/1071085/effect/walk1/2#";
