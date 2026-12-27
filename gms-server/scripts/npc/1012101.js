var letterOffered = false;

function start() {
    letterOffered = Java.type("org.gms.server.maps.NightMarketLetter").offer(cm);
    if (!letterOffered) {
        cm.sendDefault();
        return;
    }
    cm.sendYesNo("Is that the letter I've been waiting for? I've kept the key safe.\r\nWill you give me #i4031295# #b#t4031295##k in exchange for #i4031303# #b#t4031303##k?");
}

function action(mode, type, selection) {
    var accepted = letterOffered && mode === 1 && type === 1;
    letterOffered = false;
    if (!accepted) {
        cm.dispose();
        return;
    }
    if (Java.type("org.gms.server.maps.NightMarketLetter").exchange(cm)) {
        cm.sendOk("Thank you for bringing the letter. Please take #i4031303# #b#t4031303##k back to #b#p9330005##k.");
    } else {
        cm.sendOk("I couldn’t complete the exchange. Check that the quest is active, you still have the letter, and the key can fit in your Etc inventory.");
    }
}
