var letterOffered = false;

function start() {
    letterOffered = Java.type("org.gms.server.maps.NightMarketLetter").offer(cm);
    if (!letterOffered) {
        cm.sendDefault();
        return;
    }
    cm.sendYesNo("是 #b#p9330005##k 寄来的信吗？我一直替她保管着这把钥匙。\r\n要把 #i4031295# #b#t4031295##k 交给我，换取 #i4031303# #b#t4031303##k 吗？");
}

function action(mode, type, selection) {
    var accepted = letterOffered && mode === 1 && type === 1;
    letterOffered = false;
    if (!accepted) {
        cm.dispose();
        return;
    }
    if (Java.type("org.gms.server.maps.NightMarketLetter").exchange(cm)) {
        cm.sendOk("谢谢你把信送到我手上。请把 #i4031303# #b#t4031303##k 带回去交给 #b#p9330005##k 吧。");
    } else {
        cm.sendOk("这次没能换成。请确认任务仍在进行、信还在身上，其他栏也能放下钥匙。");
    }
}
