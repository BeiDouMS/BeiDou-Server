 /* 
	NPC Name: 		Divine Bird
	Map(s): 		Erev
	Description: 		Buff
*/

function start() {
	if(cm.getBossLog("新手BUFF") <=0)
	{
    cm.useItem(2022458);
	cm.useItem(2022070);
	cm.useItem(2022071);
	cm.useItem(2022423);
	cm.useItem(2022461);//双倍金币掉落
	cm.useItem(2022463);//双倍物品掉落
	cm.useItem(2022093);
	cm.setBossLog("新手BUFF");
    cm.sendOk("领取新手BUFF，祝你一臂之力");
	} 
	else {
		cm.sendOk("亲爱的冒险家,助力BUFF每天只能领取一次！");
		cm.dispose();
		return;
	}
}

function action(mode, type, selection) {
    cm.dispose();
}