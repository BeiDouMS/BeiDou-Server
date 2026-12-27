var Trial = Java.type("org.gms.server.maps.NightMarketTrial");
var destination = 0;
function start() {
    destination = Trial.offer(cm);
    Trial.present(cm, destination);
}
function action(mode, type, selection) {
    var choice = destination;
    destination = 0;
    if (choice && mode === 1 && type === 1) Trial.confirm(cm, choice);
    else cm.dispose();
}
