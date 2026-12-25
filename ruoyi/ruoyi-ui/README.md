# 萧 · 083 管理中心

[启动和部署说明](../README.md) · [集成与验收记录](../../xy_docs/ruoyi-admin-refactor-20261225/ruoyi-main.md)

基于[官方 RuoYi-Vue3 TypeScript 分支](https://gitcode.com/yangzongzhuan/RuoYi-Vue3/tree/typescript) 3.9.3，提交 `91d65691c9f0d9648f1a43088035cd411d19e7c4`。保留原作者若依的 [MIT 许可](LICENSE)。系统、监控、工具、个人中心和动态权限由若依主工程提供，游戏页面通过 `@maple` 直接编译到本站。

在本目录运行 `npm ci`、`npm run type:check`、`npm run build`。使用 `npm run dev` 启动本地管理站。管理入口为 `/login`，玩家入口为 `/portal`。初始化口令由本地脚本生成。
