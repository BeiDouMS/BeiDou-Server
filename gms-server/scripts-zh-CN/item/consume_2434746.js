function start() {
    try {
        var result = String(Java.type('org.gms.server.events.park.ParkDelivery').open(im.getPlayer(), 2434746));
        if (result === "SPACE") im.sendOk("请在消耗栏和其他栏留出足够的空间。本次未开箱。");
        else if (result !== "DELIVERED") im.sendOk("当前无法开箱，请检查背包并稍后再试。");
    } finally {
        im.dispose();
    }
}
