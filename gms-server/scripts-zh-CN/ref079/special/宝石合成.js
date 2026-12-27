
var status = -1;
var 红星星 ="#fItem/Etc/0427/04270001/Icon8/5#";
var 黄星星 ="#fItem/Etc/0427/04270001/Icon9/0#";
var 宝石内容 =Array(
Array(0,Array(4010011,2),Array(4010012,1)),
Array(0,Array(4010012,2),Array(4010013,1)),
Array(0,Array(4010013,2),Array(4010014,1)),                  
Array(0,Array(4010014,2),Array(4010015,1)),
Array(0,Array(4010015,2),Array(4010016,1)),
Array(0,Array(4010016,2),Array(4010017,1)),
Array(0,Array(4010017,2),Array(4010018,1)),
Array(0,Array(4010018,2),Array(4010019,1)),


Array(1,Array(4010021,2),Array(4010022,1)),
Array(1,Array(4010022,2),Array(4010023,1)),
Array(1,Array(4010023,2),Array(4010024,1)),
Array(1,Array(4010024,2),Array(4010025,1)),                 
Array(1,Array(4010025,2),Array(4010026,1)),
Array(1,Array(4010026,2),Array(4010027,1)),
Array(1,Array(4010027,2),Array(4010028,1)),
Array(1,Array(4010028,2),Array(4010029,1)),


Array(3,Array(4010041,2),Array(4010042,1)),
Array(3,Array(4010042,2),Array(4010043,1)),
Array(3,Array(4010043,2),Array(4010044,1)),
Array(3,Array(4010044,2),Array(4010045,1)),       
Array(3,Array(4010045,2),Array(4010046,1)),
Array(3,Array(4010046,2),Array(4010047,1)),
Array(3,Array(4010047,2),Array(4010048,1)),
Array(3,Array(4010048,2),Array(4010049,1)),




Array(2,Array(4010031,2),Array(4010032,1)),
Array(2,Array(4010032,2),Array(4010033,1)),
Array(2,Array(4010033,2),Array(4010034,1)),
Array(2,Array(4010034,2),Array(4010035,1)),
Array(2,Array(4010035,2),Array(4010036,1)),             
Array(2,Array(4010036,2),Array(4010037,1)),
Array(2,Array(4010037,2),Array(4010038,1)),
Array(2,Array(4010038,2),Array(4010039,1))




);


var 成功概率 =75;


var xz1,xz2,xz3;
function start() {
    action(1, 0, 0);
}


function action(mode, type, selection) {
	if (status >= 0 && mode == 0) {
		//cm.sendOk("感谢使用！");
		cm.dispose();
		return;
	}
    if (mode == -1) {
        cm.dispose();
    } else {
        if (mode == 1) {
            status++;
        } else {
            status--;
        }
		if (status == 0) {
			var text = "";
			    text +="            "+红星星+" #b欢迎来到 #r宝石合成 #b功能 "+红星星+"\r\n\r\n";
			text +="    #L0##k"+黄星星+" 力量宝石 "+黄星星+"#l       #k#L1#"+黄星星+" 敏捷宝石 "+黄星星+"#l\r\n\r\n";
			text +="    #L2##k"+黄星星+" 智力宝石 "+黄星星+"#l       #k#L3#"+黄星星+" 运气宝石 "+黄星星+"#l\r\n\r\n";
			
			cm.sendSimple(text);
		} else if (status == 1) {
			xz1 =selection;
			var text = "";
			    text +="            "+红星星+" #b欢迎来到 #r宝石合成 #b功能 "+红星星+"\r\n\r\n";
			for(var a=0;a<宝石内容.length;a++){
			if(宝石内容[a][0]==xz1){	
			text +="#L"+a+"# "+黄星星+" #v"+宝石内容[a][1][0]+"##k#z"+宝石内容[a][1][0]+"# * #b"+宝石内容[a][1][1]+" #k= #v"+宝石内容[a][2][0]+"##z"+宝石内容[a][2][0]+"# * #b"+宝石内容[a][2][1]+"\r\n";
			}
			}
			cm.sendSimple(text);
			
		}else if(status ==2){
			xz3=selection;
			var text = "";
			    text +="            "+红星星+" #b欢迎来到 #r宝石合成 #b功能 "+红星星+"\r\n\r\n";
				text +=""+黄星星+" #v"+宝石内容[xz3][1][0]+"##k#z"+宝石内容[xz3][1][0]+"# * #b"+宝石内容[xz3][1][1]+" #k= #v"+宝石内容[xz3][2][0]+"##z"+宝石内容[xz3][2][0]+"# * #b"+宝石内容[xz3][2][1]+"\r\n";
			text +=""+红星星+" #k请输入你要合成的数量，成功概率80% 失败不返还材料\r\n";
			text +=""+红星星+" #k一次最多可以合成100个\r\n";
			text +=""+红星星+" #k注意：成功概率只判定一次\r\n如批量合成如50个成功则都成功，50个失败则损失50个材料\r\n";
			cm.sendGetNumber(text,1,1,100);
		}else if(status ==3){
			xz2 =selection;
			if(cm.getPlayer().getItemQuantity(宝石内容[xz3][1][0],false)<宝石内容[xz3][1][1]*xz2){
			cm.sendOk("材料不足");
			cm.dispose();
			return;
			}
			cm.gainItem(宝石内容[xz3][1][0],-宝石内容[xz3][1][1]*xz2);
			var 随机 =Math.floor(Math.random()*100);
			if(随机<成功概率){
			cm.gainItem(宝石内容[xz3][2][0],xz2);
			cm.喇叭(3,"宝石合成","恭喜玩家 [" + cm.getPlayer().getName() + "] 合成了 ["+cm.getItemName(宝石内容[xz3][2][0])+"]* ["+(宝石内容[xz3][2][0],xz2)+"]");
			cm.sendOk("合成成功");
			status = -1;
			return;
			}else{
			cm.sendOk("合成失败");
			status = -1;
			return;	
			}
		}
}
}

