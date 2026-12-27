function start() {
    try {
        var result = String(Java.type('org.gms.server.events.park.ParkDelivery').open(im.getPlayer(), 2434751));
        if (result === "SPACE") im.sendOk("Please make room in both Use and Etc. Your box has not been opened.");
        else if (result !== "DELIVERED") im.sendOk("Unable to open this box. Check your inventory and try again later.");
    } finally {
        im.dispose();
    }
}
