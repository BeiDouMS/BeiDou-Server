var dialog;
function start() {
    dialog = Java.type("org.gms.server.maps.TownTravelDialog").open(cm);
}
function action(mode, type, selection) {
    if (dialog) dialog.answer(mode, type, selection);
}
