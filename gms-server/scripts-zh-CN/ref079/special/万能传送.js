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
var chosenMap = -1;
var monsters = 0;//练级地图金币基础
var towns = 0;//城市传送基础金币
var bosses = 0;
var fuben = 0;
var zhongji255 = 0;

//------------------------------------------------------------------------

var bossmaps = Array(
		
					
		Array(230040420,380000,"鱼王BOSS                  #r（消耗38万金币）#b"), 
		Array(220080000,380000,"闹钟BOSS                  #r（消耗38万金币）#b"), 
		Array(211042300,380000,"扎昆BOSS                  #r（消耗38万金币）#b"),
        Array(702070400,380000,"妖僧BOSS                  #r（消耗38万金币）#b"),
        Array(541020700,380000,"树精BOSS                  #r（消耗38万金币）#b"),		
        Array(105100100,380000,"巨魔蝙蝠                  #r（消耗38万金币）#b"),			
		Array(240040700,380000,"暗黑龙王                  #r（消耗38万金币）#b"),
        Array(270050000,380000,"品克缤BOSS                #r（消耗38万金币）#b")		
		);
//------------------------------------------------------------------------

var zhongji = Array(
		
					
		Array(450012010,1000000,"终极地图：黎曼            #r（消耗100万金币）#b"), 
		Array(450012010,1000000,"终极地图：绯红#r(暂未开放)  #r（消耗100万金币）#b"), 
        Array(450009200,1000000,"终极地图：月桥            #r（消耗100万金币）#b"),
        Array(350056009,1000000,"终极地图：黑色天堂         #r（消耗100万金币）#b")	
		);
//------------------------------------------------------------------------

var monstermaps = Array(
		Array(104040000,500,"射手训练场#r（500金币）#b　　 　　适合 1 ~ 15 级玩家"),
		Array(101010100,580,"大木林#r（580金币）#b 　　　   　 适合 8 ~ 15 级玩家"),
        Array(103000101,680,"地铁<第1地区>#r（680金币）#b　  　适合 20 ~ 25 级玩家"),
		Array(221023200,680,"玩具塔<第100层>#r（680金币）#b　  适合 25 ~ 30 级玩家"),
		Array(220010500,780,"露台大厅#r（780金币）#b           适合 25 ~ 30 级玩家"),
		Array(400030500,880,"闪耀之石森林#r（880金币）#b　 　  适合 25 ~ 35 级玩家"),
		Array(103000105,980,"地铁<第4地区>#r（980金币）#b　  　适合 35 ~ 50 级玩家"), 
		Array(100040105,1180,"巫婆森林1#r（1180金币）#b　 　　　适合 45 ~ 60 级玩家"),
		Array(701010000,1180,"上海郊外1#r（1180金币）#b　 　　　适合 45 ~ 60 级玩家"),
		Array(105040306,1280,"巨人之林#r（1280金币）#b　　 　 　适合 50 ~ 65 级玩家"),	
		Array(510000300,2280,"迷雾森林入口#r（2280金币）#b 　 　适合 55 ~ 75 级玩家"),
		Array(251010402,2380,"海盗团老巢2#r（2380金币）#b　　 　适合 65 ~ 75 级玩家"),	 
		Array(541010010,2580,"幽灵船2#r（2580金币）#b　　　 　　适合 60 ~ 80 级玩家"),
		Array(600020300,2680,"狼蛛洞穴#r（2680金币）#b　　　  　适合 80 ~ 90 级玩家"),
		Array(510001300,2780,"吸血鬼城堡#r（2780金币）#b　　  　适合 85 ~ 100 级玩家"), 
		Array(230040100,2880,"深海峡谷2#r（2880金币）#b　　 　　适合 90 ~ 100 级玩家"),
		Array(551030001,2980,"瓣瓣站最久的一环#r（2980金币）#b　适合 95 ~ 120 级玩家"),
		Array(401052102,3080,"实验室地下2层#r（3080金币）#b　   适合 100 ~ 120 级玩家"),
		Array(240040511,3280,"被遗忘的龙之巢#r（3280金币）#b  　适合 105 ~ 130 级玩家"),		  
		Array(541020000,3580,"噩梦时间塔#r（3580金币）#b　　  　适合 150 ~ 180 级玩家"),
		Array(410000101,8000,"狐狸村中段#r（8000金币）#b　　  　适合 200级玩家"),
		Array(410000121,8000,"守护灵的散步路#r（8000金币）#b　　适合 200级玩家")
		); 

//------------------------------------------------------------------------

var townmaps = Array(
		//Array(910000000,520,"自由市场#r             （消耗520金币）#b"), 
		//Array(701000210,0,"大擂台"), 
		Array(1000000,100,"彩虹岛#r         （消耗1百金币）#b"), 
		Array(104000000,500,"明珠港#r               （消耗5百金币）#b"), 
		Array(100000000,800,"射手村#r               （消耗8百金币）#b"), 
		Array(101000000,800,"魔法密林#r             （消耗8百金币）#b"), 
		Array(102000000,800,"勇士部落#r             （消耗8百金币）#b"), 
		Array(103000000,800,"废弃都市#r             （消耗8百金币）#b"), 
		Array(120000000,800,"诺特勒斯号码头#r       （消耗8百金币）#b"),
		Array(105040300,1000,"林中之城#r             （消耗1千金币）#b"),
		Array(140000000,1000,"里恩#r                 （消耗1千金币）#b"),
		Array(200000000,1000,"天空之城#r             （消耗1千金币）#b"),
		Array(211000000,5000,"冰峰雪域#r             （消耗5千金币）#b"), 
		Array(230000000,1000,"水下世界#r             （消耗1千金币）#b"),  
		Array(222000000,1000,"童话村#r               （消耗1千金币）#b"), 
		Array(220000000,5000,"玩具城#r               （消耗5千金币）#b"),
		Array(701000000,5000,"东方神州#r             （消耗5千金币）#b"),
		Array(250000000,5000,"武陵#r                 （消耗5千金币）#b"), 
		Array(702000000,1000,"少林寺#r               （消耗1千金币）#b"), 
		Array(500000000,500,"泰国#r                 （消耗5百金币）#b"),
		Array(260000000,500,"阿里安特#r             （消耗5百金币）#b"),  
		Array(600000000,500,"新叶城#r               （消耗5百金币）#b"), 
		Array(240000000,5000,"神木村#r               （消耗5千金币）#b"),  
		Array(261000000,1000,"马加提亚#r             （消耗1千金币）#b"), 
		Array(221000000,1000,"地球防御本部#r         （消耗1千金币）#b"), 
		Array(251000000,1000,"百草堂#r               （消耗1千金币）#b"),
		Array(701000200,10000,"上海豫园#r             （消耗1万金币）#b"),
		Array(550000000,10000,"吉隆大都市#r           （消耗1万金币）#b"),
		Array(130000000,1000,"圣地#r                 （消耗1千金币）#b"),
		Array(551000000,1000,"甘榜村#r               （消耗1千金币）#b"),
		Array(801000000,1000,"昭和村#r               （消耗1千金币）#b"), 
		Array(540010000,1000,"新加坡机场#r           （消耗1千金币）#b"),
		Array(300000000,1000,"艾林森林#r             （消耗1千金币）#b"), 
		Array(270000100,10000,"时间神殿#r             （消耗1万金币）#b"), 
		Array(702100000,10000,"藏经阁#r               （消耗1万金币）#b"), 
		Array(800000000,10000,"古代神社#r             （消耗1万金币）#b"), 
		Array(130000200,10000,"圣地岔路#r             （消耗1万金币）#b"),
		Array(930000010,1000,"艾琳森林#r             （消耗1千金币）#b"),
		Array(700000000,10000,"红鸾宫#r               （消耗1万金币）#b")
		//Array(749020000,0,"国庆蛋糕地图")
		);

//------------------------------------------------------------------------

var fubenmaps = Array(
        Array(109080000,0,"打椰子"),
        Array(109080010,0,"冰地"),
        Array(109040001,0,"高地跳跳"),
		Array(109030001,0,"上楼"),
		Array(109060000,0,"滚雪球"),
		Array(109010000,0,"#b寻宝"),
		Array(105040316,10,"#b森林跳跳"),	
		Array(103000900,10,"#b地铁跳跳"),    
		Array(280020000,10,"火山跳跳"), 
		Array(101000100,10,"#b忍苦跳跳") 											
		);






//------------------------------------------------------------------------
//------------------------------------------------------------------------

var paohuannmaps = Array(
        
        Array(104010001,0,"#b金银岛 : 猪的海岸#r（猪头，动物皮）#k" ),
        Array(104040000,0,"#b射手村：射手村射手训练场#r（花蘑菇盖,绿液球，）#k"),
		Array(102030300,0,"#b勇士部落：燃烧的热气#r（火野猪尖牙）#k"),
		Array(102030100,0,"#b勇士部落: 野生猪猪的领土#r（铁甲猪蹄）#k"),
		Array(102030000,0,"#b勇士部落：勇士部落西部#r（树枝,木块，树叶）#k"),
		Array(107000300,0,"#b废弃都市：鳄鱼潭Ⅰ#r（黑鳄鱼皮，鳄鱼皮，蛇皮）#k "),	
		Array(103000101,0,"#b废弃都市：地铁<第1地区>#r（蓝水灵大水珠，蝙蝠翅膀，桌布，奇妙的药,）#k "),   
        Array(102040000,0,"#b废弃都市：废都北方工地#r（三眼章鱼触角）#k "),		
		Array(100040101,0,"#b魔法密林：猴子森林Ⅰ#r（猴子娃娃,香蕉）#k "), 
		Array(100040105,0,"#b魔法密林：巫婆森林1#r（巫婆的秘制药剂）#k "),
		Array(101020009,0,"#b魔法密林：北部森林训练场#r（风独眼兽之尾）#k "),
		Array(105090000,0,"#b魔法密林：冰独眼兽洞穴#r（冰独眼兽之尾）#k"),
        Array(105060100,0,"#b林中之城：另幽深蚂蚁洞穴1Ⅰ#r（火独眼兽之尾，刺蘑菇盖，道符）#k "),//105070001 蚂蚁广场 僵尸蘑菇 火独眼兽
		Array(105080000,0,"#b林中之城：龙族打猎场#r（龙皮）#k "),
Array(110020000,0,"#b金海滩：红螃蟹海滩#r（红螃蟹钳）#k "),
Array(110040000,0,"#b金海滩：阳光沙滩#r（龟壳）#k "),
Array(200010120,0,"#b天空之城：红色庭院#r（独角狮硬角）#k "),
Array(200010000,0,"#b天空之城#r（星光精灵的星块）#k "),
Array(230010000,0,"#b水下世界：海底岔路#r（小海豹玩偶）#k "),
Array(230020100,0,"#b水下世界：海草之塔#r（虾肉）#k "),
Array(230030001,0,"#b水下世界：鱼之平原#r（海马的尾巴，海马的角）#k "),
Array(222010101,0,"#b童话村：老虎森林#r（老虎的脚印）#k "),
Array(701010300,0,"#b东方神州：徐州岔路#r（黑山羊角）#k "),
Array(211000200,0,"#b冰封雪域：冰雪山丘#r（小企鹅王的鱼）#k "),
Array(220010700,0,"#b玩具城：天空露台2#r（玩具熊猫的黄色丝带）#k "),
Array(220010900,0,"#b玩具城：天空露台4#r（熊猫娃娃）#k "),
Array(220040000,0,"#b玩具城：时间之路1#r（齿轮）#k "),
Array(221022100,0,"#b玩具塔：70层#r（玩具鼓）#k ")
								
		);






//------------------------------------------------------------------------

	function start() {
		status = -1;
		action(1, 0, 0);
		}
	function action(mode, type, selection) {
	if (mode == -1) {
		cm.sendOk("#b好的,下次再见.");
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

//------------------------------------------------------------------------

	if (status == 0) {

   	    var add = "\t\t"+彩虹+"  #e#d 万 能 传 送 #k#n  #r  "+彩虹+"#b#k#n\r\n#d           Boss地图和副本地图请前往副本大厅\r\n"+"#b#k#n\r\n"+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n#r#k\r\n";
		add += "#L0##d#e#v1102747#城市地图#v1102747##l\t\t";//"+熊猫+"    "+红爱心+"

		add += "#L1##d#e#v1312039#练级地图#v1312039##l\r\n\r\n";
		
		add += "#L99##d#e#v1001017#跑环地图#v1001017##l\t\t";
		
		add += "#L4##d#e#v1102319#跳跳地图#v1102319##l\r\n\r\n"; 
		
		add += "\r\n"+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+中条猫+"\r\n";
		cm.sendSimple (add);    

//------------------------------------------------------------------------
				
	} else if (status == 1) {

	if (selection == 0){
		var selStr = "#d　　　　　　　　　#v1102747#城市地图#v1102747##k#b";
		for (var i = 0; i < townmaps.length; i++) {
		selStr += "\r\n#L" + i + "#" + townmaps[i][2] + "";
		}
		cm.sendSimple(selStr);
		towns = 1;
		}

	if (selection == 1) {
		var selStr = "#d　　　　  　　#v1312039#多倍怪物练级地图#v1312039##k#b\r\n";
		for (var i = 0; i < monstermaps.length; i++) {
		selStr += "\r\n#L" + i + "#" + monstermaps[i][2] + "";
		}
		cm.sendSimple(selStr);
		monsters = 1;
		}
    if (selection == 99) {
		var selStr = "#d　　　　  　　#v1312039#跑环地图#v1312039##k#b\r\n";
		for (var i = 0; i < paohuannmaps.length; i++) {
		selStr += "\r\n#L" + i + "#" + paohuannmaps[i][2] + "";
		}
		cm.sendSimple(selStr);
		paohuan = 1;
		}
	if (selection == 2) {
		cm.dispose();
		cm.warp(701000210, 0);
		}
		
	if (selection == 10) {
		cm.dispose();
            cm.openNpc(9900004,6006);
		}	

    if (selection == 11 ){
		cm.dispose();
		cm.openNpc(3003332,  "BOSS重返");
	}
	if (selection == 3) {
		var selStr = "#k\r\n#d　　　　　　　　　#d#e#v4000259#BOSS地图#v4000259##k#b";
		for (var i = 0; i < bossmaps.length; i++) {
		selStr += "\r\n#L" + i + "#" + bossmaps[i][2] + "";
		}
		cm.sendSimple(selStr);
		bosses = 1;
		}

	if (selection == 4) {
		var selStr = "#d　　　　　　　　　#d#e#v1102319#跳跳地图#v1102319##k#b";
		for (var i = 0; i < fubenmaps.length; i++) {
		selStr += "\r\n#L" + i + "#" + fubenmaps[i][2] + "";
		}
		cm.sendSimple(selStr);
		fuben = 1;
		}
	if (selection == 999) {
		var selStr = "#d　　　　　　　　　#d#e#v4442200#终极地图#v4442200##k#b";
		for (var i = 0; i < zhongji.length; i++) {
		selStr += "\r\n#L" + i + "#" + zhongji[i][2] + "";
		}
		cm.sendSimple(selStr);
		zhongji255 = 1;
		}


//------------------------------------------------------------------------

	} else if (status == 2) {

	if (towns == 1) {
		cm.sendYesNo("你确定要去 " + townmaps[selection][2] + "?");
		chosenMap = selection;
		towns = 2;

	} else if (monsters == 1) {
		cm.sendYesNo("你确定要去 " + monstermaps[selection][2] + "?");
		chosenMap = selection;
		monsters = 2;

	} else if (bosses == 1) {
		cm.sendYesNo("你确定要去 " + bossmaps[selection][2] + "?");
		chosenMap = selection;
		bosses = 2;

	} else if (fuben == 1) {
		cm.sendYesNo("你确定要去 " + fubenmaps[selection][2] + "?");
		chosenMap = selection;
		fuben = 2;

		}
	  else if (zhongji255 == 1) {
		cm.sendYesNo("你确定要去 " + zhongji[selection][2] + "?");
		chosenMap = selection;
		zhongji255 = 2;

		}
		else if (paohuan == 1) {
		cm.sendYesNo("你确定要去 " + paohuannmaps[selection][2] + "?");
		chosenMap = selection;
		paohuan = 2;

		}
		

//----------------------------------------------------------------------

	} else if (status == 3) {

	if (towns == 2) {
		if(cm.getMeso()>=townmaps[chosenMap][1]){
		cm.warp(townmaps[chosenMap][0], 0);
		cm.gainMeso(-townmaps[chosenMap][1]);
		}else{
		cm.sendOk("你没有足够的金币哦!");
		}
		cm.dispose();

	} else if (monsters == 2) {
		if(cm.getMeso()>=monstermaps[chosenMap][1]){
		cm.warp(monstermaps[chosenMap][0], 0);
		cm.gainMeso(-monstermaps[chosenMap][1]);
		}else{
		cm.sendOk("你没有足够的金币哦!");
		}
		cm.dispose();

	} else if (bosses == 2) {
		if(cm.getMeso()>=bossmaps[chosenMap][1]){
		cm.warp(bossmaps[chosenMap][0], 0);
		cm.gainMeso(-bossmaps[chosenMap][1]);
		}else{
		cm.sendOk("你没有足够的金币哦!");
		}
		cm.dispose();

	} else if (fuben == 2) {
		if(cm.getMeso()>=fubenmaps[chosenMap][1]){
		cm.warp(fubenmaps[chosenMap][0], 0);
		cm.gainMeso(-fubenmaps[chosenMap][1]);
		}else{
		cm.sendOk("你没有足够的金币哦!");
		}
		cm.dispose();

                }
				else if (zhongji255 == 2) {
		if(cm.getMeso()>=zhongji[chosenMap][1]){
		cm.warp(zhongji[chosenMap][0], 0);
		cm.gainMeso(-zhongji[chosenMap][1]);
		}else{
		cm.sendOk("你没有足够的金币哦!");
		}
		cm.dispose();

                }
				else if (paohuan == 2) {
		if(cm.getMeso()>=paohuannmaps[chosenMap][1]){
		cm.warp(paohuannmaps[chosenMap][0], 0);
		cm.gainMeso(-paohuannmaps[chosenMap][1]);
		}else{
		cm.sendOk("你没有足够的金币哦!");
		}
		cm.dispose();

                }

//------------------------------------------------------------------------

		}
		}
		}
var acc = "#fEffect/CharacterEff/1112903/0/0#";//红桃心
var aaa = "#fUI/UIWindow.img/Quest/icon9/0#";//红色右箭头
var zzz = "#fUI/UIWindow.img/Quest/icon8/0#";//蓝色右箭头
var sss = "#fUI/UIWindow.img/QuestIcon/3/0#";//选择道具
var 蓝色角点 = "#fUI/UIWindow.img/PvP/Scroll/enabled/next2#";
var 蓝色箭头 = "#fUI/UIWindow/Quest/icon2/7#";

var 熊猫 = "#fCharacter/Cape/01102747/icon/#";

var 红色箭头 = "#fUI/UIWindow/Quest/icon6/7#";
var 圆形 = "#fUI/UIWindow/Quest/icon3/6#";
var 美化new = "#fUI/UIWindow/Quest/icon2/7#";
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