# zz（火狐版浏览器）v0.2.26

## v0.2.26 链式分流修正 + 去壁纸 + 内核 1.14.9

- 链式代理路由修正（分流/自动模式）：国内流量只走
  国内节点一跳（不再直连、不进链），国外流量走整链
  （国内前置 detour → 国外落地出口）；全局模式全部
  走整链。谷歌商店/服务包名与域名规则排在国内规则
  之前、走整链，不被国内规则截走；私有/局域网地址
  任何模式仍直连。国内域名解析同步只走国内节点一跳
  的 DNS，国外/谷歌解析走整链，不直连解析。
- 去掉主页壁纸：必应每日壁纸/相册选图入口、菜单与
  毛玻璃遮罩全部移除，主页与顶/底栏回不透明纯色
  主题；老版本壁纸文件启动时自动清理，旧导出文件
  里的壁纸字段导入时忽略不崩溃。
- 主页代理入口只显示「代理」二字（不带范围/状态
  文字），开/关靠图标颜色区分。
- sing-box 内核 libbox 1.14.8 → 1.14.9；代理页状态卡
  显示内核版本小字（运行时读 Libbox.version()，
  读不到用单一兜底常量）。
- 不瘦身：d8 原样打包、omni.ja 不裁剪，同 v0.2.21
  打包方式。正式签名覆盖安装保留数据
  （versionCode 30），界面版本 v0.2.26。
- 包 132,132,457 字节（约 126.0MiB），2 dex。

验证：185 单元测试全过，verify-apk 通过，
sing-box 1.14.9 内核 check 8 份真实生成配置全过
（浏览器/系统 × 分流/自动/全局链式开 6 份、双开
链式 1 份、浏览器分流非链式对照 1 份；含国内一跳、
国外整链、谷歌规则在国内规则前、私有直连）。
真机待确认：链式分流/自动国内一跳与国外整链出口、
主页纯色与代理入口、代理页内核版本显示。

## v0.2.25 去掉 BT/磁力下载

- 迪迦决定 BT 不要了，完整移除：libtorrent4j 依赖与
  .so、下载页「添加磁力链接/添加种子文件」入口、网页
  磁力链接拦截、BT 任务列表/状态机/线路切换/做种、
  sing-box bt-in 入站、BT 前台服务进度通知、相关权限
  （FOREGROUND_SERVICE_DATA_SYNC）与 FileProvider/
  file_paths、BtManager/BtService/V0222Logic 代码。
- 普通下载保留：Via 式列表分组、暂停/Range 续传/取消/
  删除、下载完点开 APK 进安装、图片/音乐等按 MIME
  打开。仅浏览器代理连接通知只显示「已连接」保留
  （节点不通显示「节点不通」）。
- 老数据兼容：旧版 browser.json 里的 BT 任务加载时
  直接丢弃不崩溃，kind/btRoute/infoHash/saveDir 旧
  字段忽略且回写不再出现；旧 btPort 偏好启动时清除。
  已下载到 zz-bt 目录的文件不自动删除。
- 不瘦身：d8 原样打包、omni.ja 不裁剪，同 v0.2.21
  打包方式。正式签名覆盖安装保留数据
  （versionCode 29），界面版本 v0.2.25。
- 包 132,124,265 字节（约 126.0MiB，比含 BT 的
  v0.2.24 小约 6.5MB），2 dex，defined=19330。

验证：186 单元测试全过（删 V0222LogicTest 7 个 BT
测试，新增 V0225LogicTest 6 个：无 BT 入口/接线/文件、
普通下载保留、旧 BT 数据丢弃不崩溃、生成配置无
bt-in、通知文案、版本与不瘦身；旧版本断言同步
0.2.25/29），sing-box check 7 份真实生成配置
（浏览器分流/全局/自动/链式、系统分流、直连、双开，
均无 bt-in）全过，verify-apk 通过（正式签名、
0.2.25/versionCode 29、包内无 libtorrent .so/类、
关键字符串无「添加磁力链接」、启动路径类齐全、
manifest 组件类 155 个名字已核）。
真机待确认：覆盖安装后旧 BT 任务不再出现、普通下载
暂停续传与点开 APK/图片/音乐、连接通知「已连接」。

## v0.2.24 未瘦身版重建（聊天直发）

- v0.2.22 瘦身版与 v0.2.23 补 keep 版真机均打开闪退，
  本版功能与 v0.2.22 一致（BT/磁力+通知改字），完全
  去掉瘦身：d8 原样打包不用 R8 收缩、omni.ja 不裁剪、
  libtorrent .so 不 strip、默认 ZIP 压缩，回到 v0.2.21
  打包方式。包 138,669,874 字节与未瘦身 v0.2.22 完全
  一致，dex defined=19991。
- 版本号 0.2.24/28 高于手机已装 0.2.23/27，可覆盖
  安装；包约 133MB 超 GitHub 上传上限，聊天直发。
- 187 单元测试全过（新增 V0224LogicTest 2 个防瘦身
  回归），verify-apk 通过，正式签名。


## v0.2.23 紧急修复 v0.2.22 打开闪退

- 根因：v0.2.22 瘦身 R8 只收缩时摇掉了 manifest
  appComponentFactory `androidx.core.app.CoreComponentFactory`
  （只被 manifest 引用、代码不可达，keep 名单漏了
  androidx.core），系统启动最先实例化它，找不到类打开
  即闪退。dex 类对比证实：v0.2.21 有、v0.2.22 无。
- 修复：proguard-rules 整包保留 androidx.core、firebase、
  datatransport、odml、dagger、inject 等反射入口包；
  verify-apk 新增启动路径类逐个断言 + manifest 组件类
  全量核对（160 个名字），同类问题打包前拦截。
- 185 单元测试全过（新增 V0223LogicTest 3 个），包
  131,256,056 字节（125.2MiB），正式签名覆盖安装
  （versionCode 27）。omni.ja locale 裁剪保留。

## v0.2.22 BT/磁力下载（走节点/直连可选）+ 通知改字

- 仅浏览器代理连接通知文案只显示「已连接」三个字
  （节点不通显示「节点不通」），不带节点名/前缀。
- 下载页加 BT/磁力：添加磁力链接（粘贴，剪贴板有磁力
  自动填）、添加本地 .torrent 种子文件、网页点磁力链接
  直接接住、已下载 .torrent 点开转 BT 添加。引擎
  libtorrent4j 2.1.0-39（MIT，底层 libtorrent BSD，
  arm64 .so 15.9MB，APK 约 +6.5MB）。
- 每任务可选线路，默认走节点：走节点经 sing-box 专用
  bt-in 入站强制走当前节点出站（分流模式也不查国内
  规则），peer/tracker/hostname 全经 SOCKS5，DHT/LSD/
  uTP/UPnP/入站全关防真实 IP 泄漏；代理未开时守卫
  暂停并提示，绝不自动降级直连。直连明确提示真实 IP
  暴露给其他下载者。任务列表标明走节点/直连，长按可
  切换线路（先移除旧会话再加入新会话，中间态不泄漏）。
- BT 任务与普通下载同列表分组：进度/速度/暂停继续/
  选择文件/做种状态与停止做种/删除任务与删文件分开
  确认/完成后打开文件（FileProvider）。下载中前台服务
  进度通知保活。种子路径安全校验防穿越，文件不自动
  打开执行。保存目录为应用外部 Download/zz-bt（系统
  Download 公共目录需 MediaStore，libtorrent 需真实路径）。
- 正式签名覆盖安装保留数据（versionCode 26）。

验证：182 单元测试全过（新增 V0222LogicTest 7 个：通知
文案、磁力解析、线路守卫不降级、种子路径安全、状态/
菜单、bt-in 强制走节点配置、接线与版本），sing-box
check 4 份含 bt-in 真实生成配置（浏览器分流/全局、系统
分流、直连无 bt 入站）全过，verify-apk 通过（3 dex
连续、libtorrent4j.so 在包、正式签名、0.2.22/
versionCode 26、defined=19991）。
真机待确认：磁力走节点下载（DHT 关、无 tr 的纯磁力
可能拿不到元数据）、直连下载、线路切换、代理关时
走节点任务暂停提示、做种与文件打开。

## v0.2.21 下载 Via 式 + 直接打开 + 通知保活 + 规则更新

- 下载页改 Via 式：下载中/已完成/失败分组，每行文件名 +
  大小/进度/速度/剩余，下载中带进度条；长按菜单打开/
  打开方式/分享/复制链接/暂停/继续/取消/删除。
- 下载完直接打开：APK 点按进系统安装（首次询问允许 zz
  安装，未授权引导去设置）；图片/音乐/视频/文档按 MIME
  打开，扩展名优先于服务器 octet-stream；无应用/文件已删
  明确提示。
- 设置去掉「更新分流规则」「后台运行设置」两行（底层
  规则更新代码保留无入口）。
- 仅浏览器代理状态栏连接通知：前台服务保活，显示已连接
  +节点名（节点不通同步文案），点通知进代理页；关代理/
  切全局系统消失（全局有 VPN 通知不重复）；设置可关
  （关后不保活并明示）。
- 分流规则集更新到官方最新：geosite-cn（sing-geosite
  20261212083538，2026-12-12）/ geoip-cn（sing-geoip
  20261212，2026-12-12），官方 rule-set 分支 .srs 内置；
  应用内更新 URL 同步修正（旧 release 链接 404，release
  附件无 .srs）。谷歌商店/服务域名（googleapis/gvt1/
  gvt2/ggpht/googleusercontent 等）强制走国外节点 +
  远程 DNS，路由与 DNS 规则均排在国内规则之前，系统侧
  另有商店/服务包名规则双保险。
- 正式签名覆盖安装保留数据（versionCode 25）。

验证：175 单元测试全过（新增 V0221LogicTest 9 个：下载
分组/进度、打开 MIME 分发、Via 菜单、设置去两行、通知
状态机、谷歌域名覆盖、双侧规则顺序、规则集资产与 URL、
版本），sing-box check 7 份真实生成配置（分流/全局/
自动/链式/系统分流/系统自动链式/直连）全过，verify-apk
通过（正式签名、0.2.21/versionCode 25）。
真机待确认：下载页分组与进度条、APK 点按安装、图片音乐
打开、仅浏览器通知出现/消失与点进代理页、谷歌商店下载。

## v0.2.20 混合式代理页 + 去端口账密锁 + 设置去导入导出

- 代理界面改混合式（小火箭 + v2rayNG 混合，方案三）：
  顶部状态卡单总开关 + 当前节点 + generate_204 延迟
  （点重测、节点不通提示保留，长按重连内核），范围三段选
  「关 / 仅浏览器 / 全局系统」，模式一行，自动模式国内/国外
  双选只在自动或链式开着时出现（校验失败强制展开先选），
  链式代理一行小开关，订阅入口行显示订阅/节点数点进订阅页
  （自动更新开关在订阅页），节点列表分组折叠占主体，
  重连内核底部小字保留。底部系统/浏览器/订阅三开关与
  三页切换全部去掉。
- 单范围语义：一套节点选择（两侧字段镜像），系统与浏览器
  不再双开不同节点。老双开关迁移：双开/只开系统 -> 全局
  系统（统一选择取系统侧，降为仅浏览器会让其他 App 静默
  直连更危险），只开浏览器 -> 仅浏览器，双关 -> 关；
  范围持久化、进程被杀恢复、VPN 被顶掉回落关保留；
  VPN 悬浮键长按断开、主页代理入口显示范围同步新语义。
- 去掉本机端口账密锁：mixed 入站无 users、Gecko 回无认证
  SOCKS5（socks_remote_dns 远程解析、failover_direct 关），
  407 自动填与 moz-proxy 弹窗路径删除，站点认证弹窗保留；
  Clash API secret 保留（不影响连网）。
- 设置里导入导出入口去掉（数据/书签导出导入四行与「数据」
  分区删除）；ExportImport 底层代码保留但界面无入口。
- 正式签名覆盖安装保留数据（versionCode 24）。

验证：166 单元测试全过（新增 V0220LogicTest 8 个：范围
迁移矩阵/被顶掉对账/标志互斥/双选行可见性/分段布局与
深浅对比度/无 users 配置/混合式接线/设置无导入导出/版本；
旧底部三列与账密断言同步更新），sing-box check 7 份真实
生成配置（直连/浏览器分流/全局/自动/链式/系统分流/
系统自动链式，均无 users）全过，verify-apk 通过
（正式签名、0.2.20/versionCode 24）。
真机待确认：开仅浏览器打开网页无弹窗、范围切换与延迟、
全局系统其他 App、自动/链式双选、订阅入口更新。

## v0.2.19 正式签名迁移（第二步，功能不变）

- 代码功能与 v0.2.18 一致，仅版本号升 v0.2.19
  （versionCode 23），改用正式 release keystore 签名
  （~/workspace/zz-signing/，不进仓库/APK/日志）。
- 换签名无法覆盖安装：先在 v0.2.18 设置里导出数据备份，
  再卸载旧版、安装 v0.2.19、设置导入数据（覆盖）恢复；
  Cookie/登录态不恢复，需重新登录各网站。
- 此后所有版本必须用同一把正式密钥签名才能覆盖升级；
  keystore 或密码丢失只能卸载重装（数据全丢），务必把
  zz-signing 目录两文件一起备份到安全地方。
- 构建脚本（manual-build.py/build.sh/Gradle）默认正式签名，
  密码只从密码文件读取不打印；ZZ_SIGN=debug 仅本地测试，
  产物单独命名，不可交付。verify-apk 断言正式证书指纹，
  debug 签名直接判失败。

## v0.2.18 审计剩余 9 件 + 全量导出 + 签名迁移第一步

签名迁移分两步：本版仍用旧 debug 签名覆盖安装，先把全量
导出做出来；导出备份后，v0.2.19 换正式签名（卸载旧版装
新版再导入恢复）。正式 keystore 已生成并试签验证，存
~/workspace/zz-signing/（权限收紧，不进仓库/APK/日志），
丢失将无法覆盖升级，务必备份。

- 无痕补漏：无痕翻译不落盘、不自动翻译；无痕下载记录只
  在内存（关无痕即清、不落盘）；地址联想不查无痕历史；
  日志不记无痕域名；无痕标签前台 FLAG_SECURE 缩略图打码。
- DNS 加密加备用：本地/远程解析全改 DoH（阿里主 + 腾讯
  doh.pub 备，远程走同侧节点/整链），evaluate/respond
  主备切换，主挂落备、权威应答不二次查；节点域名走加密
  本地解析不泄漏，失败不回落明文。
- 节点不通提示：连续 2 次测速失败延迟处显示「节点不通」，
  点数字重测，恢复自动清。
- 书签导出导入（标准 HTML）+ 全量数据导出导入：书签/历史/
  主页收藏/节点/订阅/设置/壁纸选择，含 SHA-256 校验，
  合并/覆盖两策略，导入前自动备份；不含 Cookie/登录态，
  导出文件含节点密钥界面有警告。
- 网页权限询问：摄像头/麦克风/定位/通知弹窗，可记住站点
  选择（无痕不记）；通知权限首次需要时申请。
- 切换不全量重启：查证 libbox 无真热切（reload 先关旧
  实例、Clash PUT /configs 空实现），不假装；配置未变
  跳过重启，入站不变复用 CommandServer reload 失败回退，
  入站增减全量重启，排队语义不变。
- 系统侧分流嗅探：TUN 侧 sniff tls/http 改善直连 IP
  误判（浏览器侧不加，v0.4.8 教训）；谷歌域名子集强制
  走节点防截走，私有地址仍直连。
- 规则集应用内更新：设置手动更新 geosite/geoip-cn，
  全量校验后原子替换，失败保留旧版，更新后不被内置
  覆盖；规则文件损坏降级全走节点不整核起不来。
- 浏览器开关被杀后自动恢复：开关持久化，进程重开恢复
  上次状态与节点选择（无节点/自动选不齐恢复为关并提示）；
  设置加后台运行引导（电池优化/vivo 后台管理）。
- 设置版本号行点按打开 GitHub Releases 下载新版，
  长按仍进日志。

验证：158 单元测试全过（新增 V0218LogicTest 11 个），
sing-box check 7 份真实生成配置（直连/分流/全局/自动/
双开/链式系统/无规则集降级）全过，verify-apk 通过，
正式 keystore 试签验证通过（测试包未交付）。
真机待确认：导出文件保存与导入恢复、无痕缩略图、权限
弹窗、规则更新下载、开关杀进程恢复、DNS 主备与嗅探
实际效果、系统侧切换。

## v0.2.17 审计前 5 件 + 网页缓存上限 300MB

- 堵泄漏：关云备份（allowBackup=false，节点密钥/订阅令牌/
  历史/Cookie 不被云备份与换机迁移带走）；自动模式没选齐
  或选重阻止连接并提示，不再悄悄变全局；内核切换排队合并，
  进行中再点开关/切节点/订阅更新不丢弃，按最新意图重跑。
- 数据防丢：书签/历史/节点/订阅/设置原子写+fsync+上一份
  备份，主文件损坏自动从备份恢复；保存串行队列合并快照；
  下载进度落盘节流到 5 秒（状态变化必落）。
- 系统代理时序：等 VpnService 真就绪再启动（不再猜 0.6 秒），
  先校验新配置再停旧内核，启动失败有限重试；被其他 VPN
  顶掉时通知用户并服务内重建仅浏览器配置，不等回前台。
- 本机端口加锁：mixed 入站随机账密（每进程生成不落盘），
  Clash API 加 secret。Gecko 库存 SOCKS prefs 无账密字段
  （libxul 核实），改走 HTTP 代理 407 自动填账密，
  failover_direct 关防直连泄漏；App 自发请求走 SOCKS5
  账密认证，延迟测速带 Clash secret。
- 下载完整性：断流/长度不符不标完成、转已暂停可续传；
  续传 If-Range + ETag/Last-Modified/总长校验，源文件变化
  从头下不拼坏；暂停/继续/取消状态机加锁防双线程同写；
  长按下载下到登录页明确失败提示。
- 网页磁盘缓存上限 200MB 改 300MB（capacity 307200，
  设置文案同步），其余缓存清理不变。

验证：147 单元测试全过（新增 V0217LogicTest 13 个），
sing-box check 6 份真实生成配置（直连/分流/全局/自动/
链式自动/双开，含账密与 secret）全过，verify-apk 通过。
真机待确认：开浏览器代理后网页正常打开（HTTP 代理认证
自动填）、系统代理开关、自动模式提示、下载暂停续传。

## v0.2.16 扫码页去字 + 设置清理 + 主页拖动排序 + 回前台黑屏修复

- 扫码页顶部提示字去掉，只留取景画面；「从相册选择/取消」
  按钮上移 64dp 不贴底，底栏透明。识别/相册/取消不变。
- 设置去掉「日志」「上传自测」入口；日志后台保留，长按
  设置里版本号调取（页面菜单也有日志），上传修复逻辑不动。
- 主页保存网站长按震动进拖动，拖到目标位松手保存顺序
  （列表序落盘，重启恢复）；短按打开，长按原地松手打开
  编辑/删除，与拖动不冲突。
- 切后台回来网页区黑屏修复：后台停留 >=30s 或绑定错位时
  回前台重绑 session + requestNewSurface 重绘，不刷新；
  重挂后截图采样确认全黑才 reload 兜底；短暂切回不动
  页面状态。日志标记 [resume]（不记网址全文）。

验证：134 单元测试全过（新增 V0216LogicTest 7 个），
verify-apk 通过。真机待确认：扫码页布局、拖动排序手感、
后台久了回 muse 网页版是否还黑。

## v0.2.15 界面大改：壁纸全屏 + 顶部标签栏 + 去常驻地址栏

- 壁纸铺满全屏：壁纸层移到 root 并负 margin 盖住状态栏/导航栏区，
  顶部标签栏与底部栏半透明压壁纸、白字；关壁纸或网页页回不透明
  主题栏，网页页面不受壁纸影响，insets 仍给内容让位。
- 壁纸设置搬到主页「壁纸」入口（换一张/相册/恢复每日/关闭），
  设置页壁纸项全部去掉。
- iPad Safari 式顶部标签栏：横向滑动、当前高亮、关闭叉、末尾 +，
  长按菜单（关闭/复制/分享/无痕/最近关闭），无痕有标识，当前
  标签自动滚入可见区；底部去掉多标签图标，只剩后退/前进/主页/
  +/设置（+ 长按无痕）。
- 去掉常驻地址栏：点当前标签弹出地址/搜索输入（收藏星、安全
  标识、历史建议），点空白/返回收起；主页大搜索框保留，加载
  进度条保留在标签栏下。


## v0.2.14 主页壁纸轮换 + 缓存大小优化

- 主页壁纸（像 Edge）：必应每日一图默认开，每天自动更新一张
  缓存本地，下载走 appRoute 跟随浏览器代理现状；无网/失败
  沿用上一张不白屏，失败当天不重试。设置可关（纯白/纯黑）、
  手动换一张（必应前几天轮换）、用相册图片当壁纸（复制到
  filesDir，清缓存不动）、恢复每日壁纸。壁纸上 60% 深色遮罩
  + 白字阴影，搜索框/快捷图标毛玻璃底，深浅模式对比度
  断言 >=4.5（含纯白壁纸最坏情况像素采样）。壁纸缓存只留
  最近 3 张，解码按长边 1600px 采样防 OOM。
- 缓存优化：网页磁盘缓存上限 200MB（Gecko prefs
  browser.cache.disk.capacity 等，pref 名已在 GeckoView 162
  libxul 核实，smart_size 关），内存缓存 32MB，单条 16MB。
  设置「缓存占用」分类显示（网页/图标/翻译/壁纸/上传临时/
  日志），一键清理用 StorageController ALL_CACHES 不动
  Cookie/登录，不动书签/历史/节点/订阅与已暂停下载。
  启动自动维护：上传临时 >24h、favicon 超 200 个/5MB 删
  最旧、翻译缓存 600 条/2MB 瘦身、崩溃日志超 512KB 清、
  下载残留只清孤儿/过期（已暂停/下载中 partial 绝不动）。
  清理逐文件过路径安全校验防误删。

验证：120 单元测试全过（新增 V0214LogicTest 11 个），
verify-apk 通过。真机待确认：壁纸拉取显示、开关/换图/相册、
缓存占用数字与一键清理。


## v0.2.13 开关改小 + 上传图片修复 + 下载暂停/继续

- 代理页底部三开关改与链式代理开关同尺寸（scale=1，不再放大
  溢出列宽顶出屏幕），页脚 88dp 收小到 76dp，实心红/绿/灰不变。
- 上传图片根因：Gecko FilePrompt.confirm 内部查 _data 列把
  content Uri 解析成路径，现代安卓相册 Uri 解析为 null，页面
  拿到空文件发送转圈。改选中文件先复制到 App 缓存（保留原
  文件名/MIME）再 confirm 缓存 file Uri；accept 扩展名过滤；
  失败提示+记 [upload] 日志。设置「上传自测」本地页选图
  FileReader 真读验证。
- 下载暂停/继续：点进行中暂停、点已暂停继续，列表/通知显示
  「已暂停」，长按菜单保留取消/删除。下载写 partial 文件，
  继续带 Range 续传（206 对齐追加；服务器回 200 不支持
  Range 如实提示从头下）。外部响应流暂停保留 partial，
  继续用原 URL+Range 续（无 Cookie，失败保留已暂停可重试）。
  进程被杀后遗留下载恢复为已暂停可继续。


## v0.2.12 开关实心轨道（修泛白）+ 延迟自动测

- 泛白根因：颜色值是深红/深绿，但安卓自带 Switch 轨道半透明，
  setTrackTintList 染色后叠白底成淡粉/淡绿。改自绘实心轨道/圆钮
  drawable（V0212Logic 颜色几何单一事实源）：代理页底部三开关与
  链式开关开启实心红色，设置普通开关实心绿色，关实心灰，
  圆钮白+描边+投影，深浅都实心；代理开关放大尺寸保持。
- 外观验证升级为像素断言：离屏渲染轨道到白底/黑底，采样像素
  alpha=255 且等于目标实心色（红/绿/灰×深浅×开关全覆盖），
  不再只查颜色数值。
- 延迟自动测：进代理页（从未测/过期 30s 才测）与内核重建就绪后
  （开关打开/节点/模式/链式变化）自动分侧 generate_204 测速，
  不再默认 -- 等手动点；点数字手动重测保留，没开/测不通 --，
  无后台周期轮询。分侧/整链/WG 例外沿用 v0.2.11 路径。


## v0.2.11 代理页三开关改版 + 链式代理（国内前置/国外落地）

- 代理页底部改三列：系统/浏览器/订阅每列开关在名字正上方、同时
  可见可直接开关，点名字切页选节点。页脚固定高度 88dp+灰条
  显式布局（v0.2.8 塌陷教训），内容区 weight=1 不被顶出。
  三个代理开关放大 1.3 倍、开启红色（浅 D70015/深 FF453A），
  设置里普通开关保持绿色。系统/浏览器开关旁各显示本侧延迟
  （没开/测不通 --，点数字重测），订阅列无延迟。
- 分侧测速：Clash API /proxies/{tag}/delay 按出站 tag 测
  generate_204，链式时出站带 detour 测整链；双开不同节点
  两 tag 分离不测串。Clash API 本就随配置生成，不新增入站。
  WireGuard 是 endpoint 不在 Clash outbound 表，回退经 mixed
  入口测，但只在该侧为浏览器入口生效侧时；双开且系统侧 WG
  时显示 -- 不假装分离测。
- 链式代理（方案一，每侧独立开关，默认关）：代理页系统/浏览器
  页各有「链式代理」行，复用该侧国内/国外选择。关时生成配置
  与旧版逐字一致（单测等价断言）。开时国外出站 detour 国内
  出站：走国外的流量 手机→国内（前置）→国外（落地）→网站，
  出口国外节点；远程 DNS detour 主出站跟落地走整链。分流模式
  国内直连、自动模式国内走国内节点，都不进链；全局模式全部
  流量走链（私有地址仍直连）。未选齐/选重/协议不兼容开启时
  明确提示并阻止，ConfigBuilder 同样校验抛错 fail closed；
  改选/删节点/订阅更新导致组合失效时自动关链并提示。
- 协议矩阵：落地 VLESS/VMess 时四种前置都可；落地 Hy2/WG
  （UDP）时前置须 Hy2/WG，VLESS/VMess 前置阻止（UDP 转发
  依赖服务端、WS 节点常见不支持，语义不可靠）。

验证：88 单元测试全过（新增 V0211LogicTest 7 个：链关配置等价/
链开 detour+DNS+三模式路由/校验拦截/16 组合矩阵/链状态持久化/
三列布局+红开关+延迟文案+分侧测速路径/源码接线；V029/V0210
源码断言同步新布局与版本号）。sing-box check（自建
with_wireguard 版）49 份真实生成配置全过：三模式×链开/关×
浏览器/系统/双开/双开混合 24 份 + 直连 1 份 + 允许的协议
组合 12 组×分流/全局 24 份；4 组 UDP 落地+TCP 前置组合被
校验阻止不生成。verify-apk 通过（2 dex 连续、应用代码唯一、
0.2.11/versionCode 15/label=zz、缺类 defined=19195、关键
字符串含链式代理/国内节点做前置、同一 debug 证书）。
真机未验证：三列开关观感与直接开关、两边延迟数字、链式实际
出口与速度。


## v0.2.10 下拉刷新误触发修复

- 问题：muse.ai 网页版聊天往上翻记录（手指下滑）一直刷新。
  根因 v0.2.6 下拉刷新只看外层 scrollY，聊天页外层固定高度
  永远在顶部，内部聊天区滚动被误判为顶部下拉。
- 三道门（V0210Logic）：① 设置「下拉刷新」开关，默认开、
  持久化记住，老数据无字段按开；② muse.ai 本域与任意子域
  默认不触发（fakemuse.ai / muse.ai.evil.com 不误伤）；
  ③ 扩展 content script 在 touchstart/scroll 沿触点祖先找
  overflow 可滚动容器，上报 pull-scroll-state「还能往上滚」，
  原生侧只采信与本次手势时间窗重叠、同 host、可见页的上报；
  能滚不刷新，滚到顶上报变 false 时重置下拉起点，须再继续
  拉满触发距离松手才刷新。扩展 manifest bump 到 1.2 以便
  ensureBuiltIn 更新已安装扩展。局限：content 只注入顶层
  frame，跨域 iframe 内部滚动测不到；桥未就绪/非 http 页
  无上报时靠开关与域名排除兜底。
- 普通网页顶部下拉刷新保留（开关开时）；代理/节点/订阅/
  翻译/下载/深色/文字缩放未改动，生成配置代码未触碰。

验证：81 单元测试全过（新增 V0210LogicTest 6 个：域名匹配/
开关默认与持久化往返/容器可滚判定/上报新鲜度与 host 核对/
三道门组合/源码接线断言）；content.js 内部滚动上报经 Node
假 DOM 模拟验证（能滚 true、到顶 false、去重、普通页 false）；
verify-apk 通过（2 dex 连续、应用代码唯一、0.2.10/versionCode
14/label=zz、缺类检查 defined=19191、关键字符串含 muse.ai/
下拉刷新、扩展 manifest 1.2 与 pull-scroll-state 在包内；
同一 debug 证书）。真机未验证：muse.ai 翻记录不再刷新、
普通网页下拉刷新、设置开关重启记住。


## v0.2.9 代理界面空白修复

- 真机截图：代理页只剩标题、中间右侧开关和延迟 --，模式/
  国内国外/节点列表/重连内核/底部三页全不见。v0.2.8 去掉底部
  文字后布局回归：列表页脚手架靠 wrap_content + weight 隐式
  撑开，且标签页给 listContent 设的 minimumHeight、ScrollView
  滚动位置从不重置，切到代理页内容区被顶出可视区、页脚漂移，
  残留 IME 底部 padding 还会把页脚顶到屏幕中间。
- 修复：脚手架显式布局（内容区 weight=1 占满剩余高度、
  fillViewport、页脚 wrap 贴底）；打开任何列表页重置
  minimumHeight=0、滚动回顶部、收键盘并重新派发 insets；
  代理页页脚开关行（56dp）与底部三页按键行（54dp）固定高度，
  模式按钮固定 40dp。底部仍不显示「浏览器代理/系统代理」
  文字，只留开关+延迟。布局规格见 V029Logic。

验证：75 单元测试全过（新增 V029LogicTest 2 个：布局规格/
源码布局断言）；sing-box check 6 份真实生成配置（直连/分流/
全局/自动/双开/接管）全过；verify-apk 通过（2 dex 连续、
应用代码唯一、0.2.9/label=zz、缺类检查、关键字符串含
重连内核）。真机未验证：代理页深浅模式实际显示。


## v0.2.8 站点文字缩放记住 + 代理页去文字 + 下载点按停止 + 改名 zz

- 文字缩放按网站记住：BrowserSettings 新增 siteTextZoom
  （host 小写 -> 百分比）持久化到 browser.json，重启恢复。
  Gecko fontSizeFactor 是 runtime 全局值无 per-site 接口，
  靠导航（onLocationChange）/切标签/启动时按当前 host
  切换全局比例实现；未单独设置的站跟随全局 textZoom。
  设置「文字大小」改全局比例；在网页上时另有「本站文字大小」
  入口（显示 host 与已单独记住/跟随全局），对话框可选
  80-150% 或「跟随全局」清除本站记录。清除浏览数据一并
  清站点比例（提示文案已说明）。
- 代理页底部去掉「浏览器代理/系统代理」文字（订阅页节点个数
  文字一并去掉），三页一致只留开关，浏览器页另有延迟数字
  （点数字重测），开关靠右。
- 下载点一下停止：下载列表整行点按进行中即取消下载，
  已完成点按打开，失败出菜单；长按菜单与右侧「⋯」保留。
- 软件名 f 改 zz（strings app_name、设置关于行、VPN/媒体
  通知标题），包名 com.diga.gecko 不变，覆盖安装保留数据。

验证：73 单元测试全过（新增 V028LogicTest 3 个：站点比例
优先/跟随全局、设置清除与持久化往返、下载点按动作）；
sing-box check 6 份真实生成配置（直连/分流/全局/自动/双开/
接管）全过；verify-apk 通过（2 dex 连续、应用代码唯一、
0.2.8/label=zz、缺类检查 defined=19186、关键字符串含
本站文字大小/跟随全局/zz；构建时 apksigner verify 同一
debug 证书）。真机未验证：站点比例重启恢复与切站切换、
代理页底部观感、下载点按停止、桌面图标名称刷新。


## v0.2.7 视频站弹窗闪退修复 + 主页快捷方式黑屏修复

- 弹窗闪退根因（真机日志定位）：视频站弹窗/跳转触发
  NavigationDelegate.onNewSession，旧实现走 newTab()——里面
  ensureSession 已 session.open(runtime) 并 loadUri，再把已打开的
  session 返回给 Gecko。Gecko 要求返回未打开的新实例由它 open
  绑定 window，于是 AssertionError: Must use an unopened
  GeckoSession instance 经 GeckoResult 以 UncaughtException
  冒泡整 App 闪退。与媒体服务无关（v0.2.6 媒体降级保留）。
- 修复：createSession 只建不 open；普通标签（新建/恢复/切换）
  ensureSession 负责 open（已 open 不重复）；弹窗标签
  openPopupTab 创建未打开 session、标记 handedToGecko 后返回
  Gecko，由它 open 并加载 uri，我们绝不 open/loadUri，下一帧
  再挂 GeckoView；ensureSession 对 handed 的 session 不 open
  防撞车。关闭标签 close 后引用置空、崩溃 session 置空重建，
  禁止复用已关闭/已崩溃实例。生命周期状态机见 V027Logic。
- 弹窗策略：http/https 与 about:blank（window.open 先空白后 JS
  跳转）开新标签并切换过去；intent:/tel:/market: 等非网页
  scheme 拦截返回 null 不崩，日志 [window] 记录。
- GeckoResult 兜底：扩展桥 installBuiltIn/ensureBuiltIn 链、
  StorageController.clearData 加 exceptionally 只记日志；
  onNewSession/onLoadRequest/onLoadError 与 prompt 对话框
  全 guard，失败 dismiss/拦截，不冒泡崩 App。崩溃日志保留。
- 主页快捷方式黑屏根因链：①主页覆盖时 GeckoView 用 GONE，
  SurfaceView surface 被销毁，点快捷方式重新 VISIBLE 同帧
  loadUri 首帧画到未就绪 surface，页面加载完却黑屏；
  ②navigate 只 loadUri 不校准 geckoView.setSession，view 上
  挂着别的 session 时页面在后台加载、屏幕黑面。
  修复：主页覆盖改 INVISIBLE 保 surface（主页层在上盖住）；
  showWeb 用 coverUntilFirstPaint(主题背景色) 盖首帧黑面
  （浅色白/深色黑不残留）；navigate 校准 setSession、
  syncSessionActive、下一帧再 loadUri；恢复标签首次加载
  同样等可见后下一帧 load。

验证：70 单元测试全过（新增 V027LogicTest 6 个：session 状态机/
shouldOpen/shouldCreate/只能返回未打开实例/弹窗判定/navigate
校准）；sing-box check 6 份真实生成配置（直连/分流/全局/自动/
双开/接管）全过；verify-apk 通过（2 dex 连续、应用代码唯一、
0.2.7/label=f、缺类检查 defined=19183、关键字符串含 [window]；
apksigner verify 同一 debug 证书）。真机未验证：视频站弹窗
跳转与播放、主页快捷方式打开是否还黑屏（本机无模拟器）。


## v0.2.6 视频闪退修复 + 下拉刷新 + 开关绿色 + 主页正方形入口

## v0.2.6 视频闪退修复 + 下拉刷新 + 开关绿色 + 主页正方形入口

- 视频点播放闪退修复：嫌疑链为 MediaSession.onPlay 直调旧版无保护的
  MediaPlaybackService.start()（startForegroundService 无 try/catch，
  服务内 plain startForeground 不带类型；targetSdk 36 / Android 14+
  前台服务类型与启动时机要求更严，BoxVpnService 早已带类型调用并
  降级，媒体服务没有）。任一异常从 Gecko delegate 冒泡即整 App
  闪退。现在媒体链全程 catch 降级：服务用 ServiceCompat 带
  mediaPlayback 类型 startForeground、失败降级 plain、再失败停服务；
  start/update/stop、delegate、全屏切换、通知栏动作全 guard；
  服务起不来只失去后台播放通知，视频前台继续播。日志补 [media]
  定位行（activated/play/pause/deactivated/service=ok|degraded/
  失败原因），真机再出问题看日志页即可定位。通知栏动作改
  getForegroundService，避免后台 startService 被拒。
- 下拉刷新网页：ScrollDelegate 记录每标签 scrollY，只观察
  GeckoView 触摸不拦截（页面滚动/点击照常）；页面在顶部时竖直
  下拉超 72dp 松手 reload，顶部胶囊指示「下拉刷新/松开刷新」。
  起点在左右边缘手势区、主页、全屏、横向滑动占主导时不触发，
  不抢边缘返回/前进与页面滚动。
- 所有开关开启统一绿色（浅色 1E9E4A、深色 30D158），关闭灰不变，
  对比度单测断言（与背景 ≥3:1、开/关可辨、G 通道占主导）。
- 主页书签/代理改正方形入口（52dp 圆角图标盒+下方文字，与快捷
  方式同尺寸风格、4 列网格对齐），不再显示节点信息/延迟行；
  点按分别进书签二级页/代理页。主页搜索框往下移居中
  （顶部留白 64->120dp）。

验证：64 单元测试全过（新增 V026LogicTest 4 个：开关绿色对比度/
下拉刷新判定/主页正方形入口与搜索下移/媒体降级）；sing-box check
6 份真实生成配置（直连/分流/全局/自动/双开/接管）全过；
verify-apk 通过（2 dex 连续、应用代码唯一、0.2.6/label=f、
缺类检查 defined=19174 含 MediaPlaybackService/MediaSession/media3
关键类、关键字符串含下拉刷新/松开刷新/[media]；构建时 apksigner
verify 通过同一 debug 证书）。真机未验证：视频实际播放是否恢复
（不宣称修好，若仍闪退看日志页 [media] 与崩溃堆栈）、下拉刷新
手感、开关绿色观感、主页正方形入口与搜索居中观感。


## v0.2.5 开关深蓝 + 文字缩放 + 连接悬浮一直显示 + 下载长按修复

- 所有开关开启统一深蓝色：设置深色模式/广告拦截等普通开关与代理
  三页开关同色（浅色 005FCC、深色 0066E0），关闭轨道可辨灰
  （浅色 C7C7CC、深色 48484A，不再用近白分隔线色）。旧版普通
  开关强调蓝 007AFF/0A84FF 真机上浅蓝发白、开没开看不清。
  对比度单测断言（开启色比旧强调蓝深、与背景 ≥3:1、开/关可辨）。
- 文字大小百分比缩放：设置「浏览」区新增「文字大小」单选
  80/90/100/110/120/150%，经 Gecko fontSizeFactor 生效
  （runtime 创建时写入 + 切换时 setFontSizeFactor 即时生效，
  automaticFontSizeAdjustment 关掉以百分比为准），存量
  textZoom 字段持久化记住，异常值吸附最近档位。
- 连接悬浮键一直显示：开/关代理都在（主页/网页），小长方形
  64×30dp 内「已连接」（绿底）/「未连接」（灰底）代替 vpn
  三字母，状态随双开关实时更新；拖动记位置、点按进代理页、
  长按断开（未连接时长按无操作）。
- 下载长按取消/删除修复入口：v0.2.2 长按监听挂在 viaRow 标题的
  parent（行内文字容器）上，箭头/右侧区域长按无反应且无可见
  入口，用户找不到。改整行+所有子 View 都挂长按，右侧加可见
  「⋯」点按出菜单；菜单动作按状态（进行中取消下载+删除、
  已完成打开+删除、失败只删除），取消停流删临时文件、
  删除清记录+文件+通知（原有逻辑不变）。

验证：60 单元测试全过（新增 V025LogicTest 4 个：开关深蓝对比度/
文字缩放档位与持久化/连接悬浮文案底色尺寸/下载菜单动作）；
sing-box check 6 份真实生成配置（直连/分流/全局/自动/双开/接管）
全过；verify-apk 通过（2 dex 连续、应用代码唯一、0.2.5/label=f、
缺类检查 defined=19172、关键字符串含已连接/未连接/文字大小/删除）。
真机未验证：开关深蓝观感、文字缩放实际效果、连接悬浮常显手感、
下载长按/⋯ 菜单实际取消删除。

## v0.2.4 悬浮拖动修复 + 扫码导入/本地折叠 + 添加到主页

- vpn 悬浮拖动就断开根因：旧 attachDrag 触摸监听在 ACTION_DOWN 与
  未超阈值的 MOVE 都 return false，View 长按计时照常跑；位移超阈值后
  监听 return true 消费 MOVE，View 收不到 MOVE 取消长按，拖着超过
  长按时长就误触发长按断开（翻译键同理会误弹菜单）。改监听全程消费、
  自管点按/长按/拖动三判定：位移超 8dp = 拖动并取消长按计时（只移动
  记位置），按住不动满 500ms = 长按，其余抬手 = 点按。
- 代理开关开启颜色加深一档：浅色 007AFF→005FCC、深色 0A84FF→0066E0
  （只代理页底部开关，设置普通开关不变；对比度单测断言）。
- 主页扫码入口改名为正方形扫码图标（强调色四角取景框+中心方块，
  24dp，深浅随主题），去掉「扫码」文字；多标签小正方形图标字号
  20→15 再改小一号；主页搜索框上面的 f 去掉，搜索框上移留白。
- 网页「添加到主页」：页面菜单（⋯）加入口，当前网站加为主页快捷方式
  （页面标题+网址，favicon 由主页渲染时经内核抓取缓存）；同网址
  （规范化去尾斜杠/主机小写）重复添加提示「已在主页」；无痕标签与
  非 http/https 页面不收。
- 代理界面二维码导入节点：右上角 + 菜单加「扫码导入节点」，相机+相册
  复用扫码组件，四协议（VLESS/Hy2/VMess/WireGuard，含 hy2/wg 别名）
  解析导入；扫到非节点链接提示「这不是节点链接」回代理页。顺带补
  QrContent 分类漏掉的 vmess/wireguard（主页扫码同样受益）。
- 本地导入节点单独可折叠列表：代理页系统/浏览器两页本地节点收进
  「本地节点」分组（标题+个数+▾/▸），与订阅分组分开，展开/收起状态
  持久化记住（BrowserSettings.localNodesExpanded，默认展开，老数据
  无字段默认展开）；导入成功自动展开；节点点选/编辑/删除/设国内国外
  不受影响。

验证：56 单元测试全过（新增 V024LogicTest 6 个：拖动阈值/代理开关
深蓝对比度/图标尺寸/添加到主页去重/扫码四协议/本地分组展开持久化）；
sing-box check 6 份真实生成配置（直连/分流/全局/自动/双开/接管）
全过；verify-apk 通过（2 dex 连续、应用代码唯一、0.2.4/label=f、
缺类检查 defined=19168、关键字符串含添加到主页/扫码导入节点/本地节点）。
真机未验证：vpn 拖动不误断开与长按断开手感、扫码导入真机取景、
添加到主页后 favicon 显示、本地分组折叠观感。

## v0.2.3 深色重做 + 主页节点信息 + 耗电优化

- 深色根因：v0.2.2 applyTheme 在 onCreate 对已按当前模式建好的 View
  树无条件遍历换色，且按颜色值反推角色——白色既是浅色背景又是深色
  文字、黑色既是浅色文字又是深色背景、E5E5EA 既是浅色分隔线又是
  深色图标色，映射不幂等，一跑就翻转（真机截图：浅色下地址/搜索框
  黑底、深色下白底、设置行标题隐形只剩值、底部图标近隐形；日志/
  错误页文字从未设色，深色下黑字黑底）。重做为显式角色注册表
  （V023Logic ROLE_* + WeakHashMap）：View 建时登记背景/渐变/文字/
  输入框/Switch 角色，切换按角色赋当前模式色，重复调用幂等；
  逐页覆盖主页/设置/代理/标签/下载/日志/错误/对话框输入框。
  浅色恢复白底黑字+浅灰输入框，深色黑底白字+深灰输入框，
  对比度单测断言（正文≥7:1、次要/图标/强调≥3:1）。
- vpn 悬浮图标改小长方形 52×30dp 圆角 8（内含 vpn 三字母，
  拖动/点按进代理页/长按断开不变，定位按实际尺寸算）。
- 多标签方块数字去掉，改回原小正方形。
- 主页代理行去掉开关：只显示当前连接节点信息（浏览器开显示浏览器
  侧节点、只开系统显示系统侧、都关显示「未连接 · 节点名」）+ 延迟
  （点数字重测），整行点按进代理页。
- 耗电优化：①系统代理被顶掉轮询 1.5s→5s 且只在前台跑
  （onPause 停、onResume 恢复）；②历史记录落盘去抖 3s（页面多次
  location/title 变化合并一次写 browser.json，onPause 刷掉）；
  ③后台标签冻结（GeckoSession.setActive 只有当前标签/媒体播放中
  为 true，切标签/进后台同步，媒体后台播放不受影响）；
  ④内核日志本已 warn 级且每次启动删旧 box.log，保持不变。
  fail-closed/双开关接管/订阅 24h 检查（仅启动时）不变。

验证：50 单元测试全过（新增 V023LogicTest 4 个：双模式对比度/
浅色恢复/主页节点信息/耗电参数）；sing-box check 6 份真实生成配置
（直连/分流/全局/自动/双开/接管）全过；verify-apk 通过（2 dex
连续、应用代码唯一、0.2.3/label=f、缺类检查 defined=19166、
关键字符串含 0.2.3/未连接/vpn/深色模式）。真机未验证：深浅两模式
各页观感、vpn 长方形手感、后台标签冻结后切回恢复、耗电实际降幅。

## v0.2.2 深色模式 + 下载/图标/日志修复

- 深色模式：设置「浏览」区开关（开/关，复用 darkTheme 字段持久化，
  不跟随系统）。界面调色板动态切换（已有 View 遍历换色、对话框深色
  主题、状态/导航栏配色），网页经 Gecko preferredColorScheme
  （runtime 创建时写入 + 切换时 setPreferredColorScheme）即时生效。
- 下载取消/删除：列表点按/长按菜单——进行中可取消（DownloadManager
  关 socket + external response 流关流、删临时文件、通知取消、记录标
  已取消不误报失败），任何状态可删除（先取消再删记录+本地文件+通知，
  已删 id 防下载线程回写复活）。
- 主页收藏网站图标：快捷方式自动抓 favicon（经 appRoute 内核
  fail-closed 不直连，首页 icon 声明优先 + /favicon.ico 兜底），
  内存+磁盘缓存（files/favicon/），失败 30 分钟退避、首字母占位；
  已有快捷方式刷新主页时补抓。注：.ico 格式 Android 解不了时退占位。
- VPN 悬浮图标改小写 vpn 三字母（拖动/点按进代理页/长按断开不变）。
- 代理界面功能区之间加灰条：模式/国内国外/节点列表/重连内核之间、
  订阅列表与添加之间、底部开关行上方。
- 软件图标蓝地球再改小（半径 27→21，白底不变，自适应矢量+各密度
  PNG 重生，提取目检）。
- 日志清除修复：原按钮只清崩溃日志，改「清除日志」清 App 日志+
  崩溃日志+内核 box.log（截断），界面立即刷新。
- 多标签小正方形内显示标签数量数字（99+ 上限），增删标签实时更新。

验证：46 单元测试全过（新增 V022LogicTest 4 个：标签数/下载判定/
favicon 退避/调色板映射）；sing-box check 6 份真实生成配置
（直连/分流/全局/自动/双开/接管）全过；verify-apk 通过（2 dex
连续、应用代码唯一、0.2.2/label=f、缺类检查 defined=19167、
关键字符串含深色模式/清除日志/取消下载/vpn）。真机未验证：深色下
各页观感与网页深色、下载取消实际停流、favicon 实抓、桌面图标刷新。

## v0.2.1 翻译修复 + 节点编辑

- 翻译不能用根因：扩展 manifest 缺 `geckoViewAddons` 权限。GeckoView
  文档明确 native messaging（connectNative/sendNativeMessage）只有带
  该权限才可用，v0.2.0 只写了 nativeMessaging，background 的
  connectNative 永远连不上，桥从未就绪（广告拦截同样没生效）。
  修复：manifest 加 geckoViewAddons、version 1.0→1.1（覆盖安装靠
  version 变化更新扩展）；桥加定位日志（安装 id/version/enabled、
  native port 连通、content 注册、extract 转发/提取段数、填回段数），
  点「译」时桥未就绪会重试安装；失败仍不弹窗只记日志。
- 重连内核加成功/失败 toast（用户明确要求）。
- 代理页去掉导入/剪贴板提示文字：右上角改为「+」菜单
  （导入节点/从剪贴板导入），空节点/订阅自动更新提示行删除。
- 底部栏主页图标 24→19、多标签图标 17→14，改小一号。
- 软件图标改白底蓝色小地球（自适应矢量+各密度 PNG，提取目检）。
- 节点查看/编辑/保存：节点行右侧「›」或长按菜单进节点详情，
  名称/服务器/端口/UUID或密码/SNI/传输/路径/Host/Flow 等按协议
  拆表单，保存重新生成 outbound 并持久化、自动重建内核生效；
  底部分享链接可复制，改链接保存按新链接重新解析（保留 id/订阅来源）。

验证：42 单元测试全过（新增 V021LogicTest 5 个：manifest 权限/
version、VLESS-WS/Hy2/WG 编辑往返、改链接重解析、端口校验）；
sing-box check 6 份真实配置（含编辑后节点）全过；verify-apk 通过
（2 dex 连续、应用代码唯一、0.2.1/label=f、缺类检查
defined=19161、扩展 geckoViewAddons+version 已 bump、关键字符串）。
真机未验证：翻译实际提取/填回、广告拦截实拦、节点编辑保存后
连接、桌面图标刷新。

## v0.2.0 z 功能搬运版

迪迦真机确认 muse.ai/iCloud 在 f 里可打开后，决定把 z 功能搬到火狐版主用 f。
本版一版齐（逻辑层 17 个文件从 z 移植改包名，界面纯 Java 手工 View 重写）：

- 界面：主页（居中搜索、快捷方式默认 Google 可编辑、书签二级入口、代理图标行
  +generate_204 延迟点数字重测、扫码）、底部 6 纯图标（后退/前进/主页/小方块
  标签/+/设置）、标签页贴底从下往上排、Via 式设置列表、白底 Safari 淡蓝、
  边缘手势返回/前进（淡蓝箭头提示）、地址栏建议、星标收藏、页面菜单。
- 代理页：底部三页（系统/浏览器/订阅，记住上次页）、开关在底部三按键上方、
  模式横排、国内/国外折叠、节点纯列表（订阅节点分组展开点选、来源标注）、
  订阅添加/更新/24h 自动更新（开关关只停自动更新，节点保留可选）、
  浏览器页延迟、VPN 悬浮图标可拖贴边（点按进代理页/长按断开双开关）。
- 书签/历史：添加/编辑/删除、主页书签二级菜单、历史记录、地址栏建议、
  标签持久化恢复、最近关闭。
- 翻译：整页翻译+悬浮「译」键可拖贴边（点按翻译/切回、长按一直翻译/隐藏）、
  一直翻译名单（设置二级菜单可取消）、缓存落盘/去重/可见区优先/分批渐进填回/
  退避/通道冷却（clients5→gtx→MyMemory，同 z），失败不弹窗只记日志。
  经内置扩展桥（assets/diga-bridge，nativeMessaging）提取/填回文本。
- 下载：external response 流式落盘+长按下载经 ProxyHttp 走内核，下载列表与
  通知栏实时网速/剩余时间；长按链接菜单（新标签/无痕/复制/分享/二维码/下载）、
  保存图片、文件上传（PromptDelegate）、扫码（CameraX+MLKit 相机+相册）。
- 广告拦截：内置扩展 webRequestBlocking 按域名集合拦子资源（不拦主框架）+
  Gecko 跟踪保护，规则更新（StevenBlack，经内核拉取）、本站放行/取消；
  浏览器标识五预设（Gecko UA override，安卓=引擎默认）；视频全屏沉浸隐藏
  系统栏+后台播放前台服务通知控制（MediaSession，suspendMediaWhenInactive 关）；
  无痕标签（Gecko private session）、查找页内、分享、清除浏览数据
  （StorageController）、外部链接 VIEW 打开。
- 保持：双开关接管、四协议、fail-closed（App 自发请求统一走
  Socks(mixedPort)，内核挂了失败不直连）、崩溃日志/错误页、insets 修复、日志页。

限制/待真机验证：扩展桥 webRequestBlocking 与 nativeMessaging 在 GeckoView
内置扩展中的实际生效、翻译提取/填回、扫码相机、视频息屏播放（vivo 后台策略）、
边缘手势与系统手势冲突、订阅真机拉取。深色模式/文字缩放未搬（设置无此项）。

验证：37 单元测试全过（6 旧+31 新 V020LogicTest）；sing-box check 6 份
真实生成配置（直连/分流/全局/自动/双开/接管）全过；verify-apk 通过
（2 dex 连续、应用代码唯一、0.2.0/label=f、缺类检查 defined=19150、
扩展桥 assets 在包、关键字符串在 dex）。包约 126MB（+CameraX/MLKit）。


## v0.1.2 状态栏/导航栏重叠修复

targetSdk 36 在 Android 15+ 强制 edge-to-edge，v0.1.1 根布局没处理
insets，真机上地址栏与状态栏、底部栏与系统导航栏重叠。修复同 z 的
statusBarsPadding/navigationBarsPadding 手感：MainActivity 根布局
setDecorFitsSystemWindows(false)（旧系统用 LAYOUT_FULLSCREEN/
HIDE_NAVIGATION 标志），OnApplyWindowInsetsListener 把 systemBars +
displayCutout insets 转成根 padding，浏览器/代理/日志/错误页与
GeckoView 一并内缩；手势/三键导航按系统给的底部 insets 走，横屏
侧边导航栏/刘海走左右 padding；键盘弹出时底部取 max(导航栏, IME)。
真机确认 muse.ai/iCloud 在 f 里可打开（z 黑屏的两个站）。

## v0.1.1 闪退修复（v0.1.0 打开即闪退根因）

手工打包依赖选错 KMP 变体：`androidx.collection:collection` 与
`androidx.lifecycle:lifecycle-common` 本体是空壳元数据包，真类在
`collection-jvm` / `lifecycle-common-jvm` 里。v0.1.0 的 dex 里没有
ArrayMap、Lifecycle、LifecycleOwner 等类，androidx.startup 的
InitializationProvider 在 Application.onCreate 之前初始化
ProcessLifecycleInitializer 时 NoClassDefFoundError，界面还没出来就闪退，
且崩溃处理器装在 onCreate 里根本来不及记录。另漏了 media3 运行时依赖
guava（ImmutableList 等）。

修复：依赖换 -jvm 变体 + 补 guava/failureaccess（去掉与 guava 重复的
listenablefuture 空壳）；manifest-merger 真正跑通（去掉 manifest 里
uses-sdk、传 MIN/TARGET_SDK_VERSION、merger classpath 补 gson），
${applicationId} 占位符已替换、appComponentFactory 已合并；
崩溃日志改在 attachBaseContext 安装（provider 崩溃也能记），日志页最上面
展示上次崩溃堆栈 crash.log（可复制/清除）；Gecko 初始化 catch Throwable，
失败显示错误页（重试/看日志/复制错误）不闪退。
verify-apk.sh 新增 dex 缺类检查（引用未定义类 + 启动关键类），防再犯。

GeckoView 引擎 + sing-box 双开关，与 z（com.diga.browser）共存。
包名 com.diga.gecko，应用名 f，交付文件 ~/workspace/火狐.apk，
同 z 签名密钥，仅 arm64。

## 引擎与代理机制

- GeckoView 162.0.20261204170453（Mozilla Maven 官方 AAR，arm64-v8a），
  sing-box libbox v1.14.9（v0.2.26 起由 1.14.8 升级）。
- Gecko 代理走配置文件 prefs（geckoview-config.yaml，runtime 创建前写入）：
  network.proxy.type=1、socks=127.0.0.1、socks_port=固定随机端口
  （首次生成后持久化）、socks_version=5、socks_remote_dns=true
  （域名交 sing-box/节点解析）、no_proxies_on 为空；
  media.peerconnection.enabled=false 防 WebRTC 绕过代理。
- 内核常驻固定端口：浏览器开关关 -> 浏览器入口 direct 出站；
  开 -> 浏览器侧节点/模式；只开系统 -> 浏览器入口按系统侧选择接管
  （同 z v0.4.1）；双开 -> 浏览器走浏览器侧、其他 App 走系统 TUN。
  切换开关/节点/模式只重建 sing-box 配置，Gecko runtime 不重启，
  代理 prefs 不变所以立即对新连接生效。
- fail-closed：内核重建失败时固定端口无人监听，Gecko 连接失败，
  不会直连泄露；代理页「重连内核」可重试。首屏先起内核再建 Gecko。
- 四协议（VLESS/Hysteria2/VMess/WireGuard）节点解析、ConfigBuilder、
  双开关/接管、BoxVpnService 复用 z 代码（改包名；ConfigBuilder 新增
  direct 侧支持，CoreController 新增固定端口参数）。

## 第一版功能（v0.1.x）

地址栏（网址/Google 搜索）、后退/前进/主页/刷新、多标签
（新建/切换/关闭、新窗口开新标签）、主页 Google、代理页
（双开关+分流/全局/自动+节点列表，点选节点、长按设国内/国外/删除）、
节点导入（粘贴/剪贴板，可多行）、日志页（App+内核日志，可复制）。

## 已知限制

- WebRTC 全局关闭（直连时也关）。
- 内核常驻（直连也走本地 mixed 入口），耗电略高于纯直连。
- 书签导入未做（同 z 暂缓）。

## 构建

python3 manual-build.py（全手工 aapt2/kotlinc/javac/d8；Gradle daemon
回环在本机当前不可用，z 工程同样失败；GeckoView 依赖预下载到
~/toolchain/local-maven）。build.sh 为 Gradle 版备用。
./run-tests.sh 跑单元测试；./verify-apk.sh 自查交付包。

## 仓库说明

- 本仓库只含源码。`app/libs/libbox.aar`（sing-box 内核，约 115MB）
  超过 GitHub 单文件上限，未入仓；构建前需自备该文件放到
  `app/libs/` 下。
- 启动图标 PNG 与 `app/src/main/assets/ruleset/*.srs` 规则集为
  二进制文件，未随源码快照入仓；重新构建时需一并补齐。
- APK 安装包不进仓库，后续通过 GitHub Releases 发布。
