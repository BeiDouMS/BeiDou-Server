/*
 *
 *  此脚本由冒险岛制作完成
 * 
 *
 */


var status = 0;

function start() 
	{
	status = -1;
	action(1, 0, 0);
	}

function action(mode, type, selection)
{
	var nextmap = cm.getC().getChannelServer().getMapFactory().getMap(910000016);
	if (mode == -1)
	{
		cm.dispose();
	}
	else if (mode == 0)
	{
		cm.sendOk("好的如果要挑战随时来找我.");
		cm.dispose();
	} 
	else 
	{
	if (mode == 1)
	status++;
	else
	status--;
		
	if (status == 0)
	{	
			if (cm.getPlayerCount(105200410) > 0){
	            cm.sendOk("已经有人挑战你无法进入！");
                    cm.dispose();
			}else{
				cm.sendYesNo("你是否要挑战进阶贝伦#i3994117#召唤使用#v4033611#！");
			}
		//}
	}
	else if (status == 1) 
	{ 	
		var party = cm.getPlayer().getParty();		
		if (party == null || party.getLeader().getId() != cm.getPlayer().getId()) {
                    cm.sendOk("你不是队长。请你们队长来说话吧！");
                    cm.dispose();
                }else if (cm.getLevel() < 190){
			cm.sendOk("#r190#k级以下玩家不能挑战!");
			cm.dispose();
			}else if(cm.getBossLog("beilun") >5) {
	            cm.sendOk("您好,系统限定每天只能挑战5次,如果强行进入,会被系统弹回来的!");
                    cm.dispose();

		}else if(party.getMembers().size() < 1) {
	            cm.sendOk("需要 2 人以上的组队才能进入！!");
                    cm.dispose();
	}else if(cm.itemQuantity(4033611) < 1) 
{ 

	            cm.sendOk("你没有#z4033611#能够证明你的实力...");
                    cm.dispose();
 
		}else{
if(cm.getMonsterCount(105200410) <= 100){
		

	
}			cm.setBossLog("beilun");
  var FantMap = cm.getMap(105200410);

                     FantMap.resetFully();

			nextmap.resetReactors();			
			//cm.getEventManager("beilun").startInstance(cm.getParty(),cm.getMap());
                        cm.spawnMobOnMap(8930001,1,-1635,443,105200410);
                        cm.spawnMobOnMap(8930001,1,-1397,443,105200410);
                        cm.spawnMobOnMap(8930001,1,-1123,443,105200410);
                        cm.spawnMobOnMap(8930001,1,-690,443,105200410);
                        cm.spawnMobOnMap(8930001,1,203,443,105200410);
                        cm.spawnMobOnMap(8930001,1,452,443,105200410);
                        cm.spawnMobOnMap(8930001,1,667,443,105200410);
                        cm.spawnMobOnMap(8930001,1,957,443,105200410);
                        cm.spawnMobOnMap(8930000,1,-197,443,105200410,86236969606);

//Packages.handling.world.World.Broadcast.broadcastMessage(Packages.tools.MaplePacketCreator.startMapEffect("【巨大的树根】:[" + cm.getChar().getName() + "]带领队伍挑战进阶贝伦！", 5121006, true));
//cm.喇叭(2, "[" + cm.getPlayer().getName() + "]带领队伍挑战巨大的树根-贝伦！~~");
                                cm.gainItem(4033611, -1);
                                cm.warpParty(105200410);
                                //cm.serverNotice("『巨大的树根』：【" + cm.getChar().getName() + "】带领队伍挑战进阶贝伦！");
                                //cm.setmoneyb(-100);
			cm.dispose();
		}
	}
}
}