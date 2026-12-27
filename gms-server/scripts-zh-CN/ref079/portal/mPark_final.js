function enter(pi) {
    if (pi.getMap().getAllMonstersThreadsafe().size() == 0) 
	{
		if(pi.getMapId()== 952020500)
		{
			pi.givePartyItems(4001129, 1);
			pi.warpParty(951000000,0); //next
			pi.playerMessage(5, "完成普通难度怪物公园，奖励1个纪念币");
		}
		else if(pi.getMapId()== 952030500)
		{
			pi.givePartyItems(4001129, 2);
			pi.warpParty(951000000,0); //next
			pi.playerMessage(5, "完成进阶难度怪物公园，奖励2个纪念币");
		}
		else if(pi.getMapId()== 952040500)
		{
			pi.givePartyItems(4001129, 2);
			pi.warpParty(951000000,0); //next
			pi.playerMessage(5, "完成困难难度怪物公园，奖励3个纪念币");
		}
		else
		{
			pi.givePartyItems(4001129, 1);
			pi.warpParty(951000000,0); //next
			pi.playerMessage(5, "完成怪物公园，奖励1个纪念币");
		}
    } 
	else 
	{
		pi.playerMessage(5, "怪物还没有清理干净");
    }
}