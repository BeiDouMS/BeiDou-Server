// 103050000/out00 对应本服的脚本门。083 废弃都市没有 dual00，
// 与 GenericPortal 缺少同名落点时一致，使用已核对的 0 号出生点。
function enter(pi) {
    if (pi.getMapId() !== 103050000) {
        return false;
    }
    pi.warp(103000000, 0);
    return true;
}
