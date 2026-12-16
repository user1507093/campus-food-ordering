# 校园点餐系统 · Campus Food Ordering System

![Vue 3](https://img.shields.io/badge/Vue-3-42b883?logo=vue.js&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F?logo=springboot&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-8-4479A1?logo=mysql&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue)

一个面向校园食堂的前后端分离点餐系统：顾客在手机浏览器完成「看菜 → 选规格 → 加购 → 用券 → 下单 → 支付 → 取餐 → 评价」，商家在后台完成「接单 → 制作 → 出餐 → 完成」，并配有经营看板与 AI 点餐。

![项目封面](docs/social-preview.png)

> 演示账号：顾客 `demo / 123456`，商家 `admin / admin123`（仅用于本地体验，部署到公网前请修改）。

## 项目简介

校园食堂的点餐场景有几个特点：菜品有份量、辣度、加料等多种规格；高峰期需要提前预约取餐；宿舍配送和到店自取并存；商家需要快速出餐而不是完整的外卖后台。

这个项目围绕这些场景做了一套完整实现，包含 11 张数据表、40 余个 REST 接口、顾客端与商家端两套界面，并在云服务器上以 Nginx + systemd 的方式实际部署运行过。

## 功能特性

**顾客端**

- 今日菜单：分类筛选、关键词搜索、综合/销量/价格排序、营业状态提示
- 菜品详情：份量、辣度、加料多规格选择，价格实时联动，每单限购
- 购物车：按「菜品 + 规格」分行，满减优惠券（门槛、有效期、临期提醒）
- 取餐方式：配送到宿舍 / 到店自取，支持预约取餐、餐具需求、订单备注
- 支付与取餐：余额或校园卡支付，支付后生成 4 位取餐码，订单状态实时流转
- 售后：取消订单、退款申请、星级 + 标签评价
- 我的：钱包充值/流水、优惠券、地址簿、收藏、个人资料
- AI 点餐：自然语言描述口味或预算，回复中的菜品解析为卡片，一键加入购物车；模型不可用时自动回退本地关键词推荐

**商家端**

- 经营看板：今日订单、营业额、待处理、退款、在售菜品、完成/取消、客单价，近 7 日营业额柱状图，订单状态与热销 Top 5
- 订单处理：退款申请 / 待处理 / 全部 / 已完成 / 已取消分组，接单、取消、打印小票
- 出餐队列：待制作 / 制作中 / 待取餐三列，一键推进状态，新订单语音播报
- 菜品管理：搜索、改价、改库存、沽清、补货、上下架、规格编辑、删除
- 分类管理：分类键、名称、排序

## 技术栈

| 分层 | 选型 |
| --- | --- |
| 前端 | Vue 3（`<script setup>`）、Vue Router、Pinia、Vite、原生 CSS 变量 + Flex 布局 |
| 后端 | Java 17、Spring Boot 4.2、Spring Web MVC、Spring Data JPA、Bean Validation |
| 数据库 | MySQL 8（JPA 自动建表 + 初始化数据） |
| 认证 | HMAC-SHA256 签名令牌（7 天有效）+ PBKDF2 密码哈希 |
| AI | SiliconFlow 大模型接口（DeepSeek-V3.2），密钥仅从环境变量读取 |
| 部署 | Nginx（静态资源 + `/api` 反向代理）、systemd、云服务器 |

## 系统架构

```mermaid
flowchart LR
  A[手机浏览器 / 桌面浏览器] --> B[Nginx]
  B -->|静态资源| C[Vue 3 单页应用]
  B -->|/api 反向代理| D[Spring Boot]
  D --> E[(MySQL 8)]
  D --> F[SiliconFlow 大模型]
```

前端按 `views / components / stores / api / utils` 分层，后端按 `entity / repository / service / web` 分层，接口统一 JSON，登录态放在 `Authorization` 请求头。

## 技术亮点

- **订单金额不以客户端为准**：下单时服务端按菜品编号重新读取单价、叠加规格加价，再计算优惠与实付，避免改价或伪造金额。
- **库存、优惠券、订单在同一事务内完成**：扣库存、核销优惠券、写订单与明细要么全部成功，要么全部回滚。
- **规格快照**：菜品规格以 JSON 存储，下单时把选中的规格文本与单价写入订单明细，商家后续改价不影响历史订单。
- **轻量令牌认证**：不引入完整 Spring Security，使用 HMAC-SHA256 对「用户编号 + 角色 + 过期时间」签名，配合 PBKDF2 密码哈希。
- **AI 可用性兜底**：大模型接口超时或密钥缺失时自动降级为本地关键词推荐，页面不会卡在“正在思考”。
- **移动端优先**：页面宽度限制 480 px、底部固定操作栏、购物车与订单状态轮询，适配手机浏览器。

## 快速开始

### 1. 后端

```bash
cd backend
# 先在 MySQL 中创建数据库 campus_order（字符集 utf8mb4）
export DB_USERNAME=root
export DB_PASSWORD=你的数据库密码
export AI_API_KEY=你的大模型密钥   # 可选；不配置时 AI 点餐使用本地关键词兜底
mvn spring-boot:run
```

Windows PowerShell：

```powershell
$env:DB_USERNAME="root"
$env:DB_PASSWORD="你的数据库密码"
mvn spring-boot:run
```

首次启动会自动建表并写入分类、菜品、演示账号、地址与优惠券。后端默认监听 `8080`。

### 2. 前端

```bash
cd campus-order
npm install
npm run dev
```

开发服务器会把 `/api` 代理到 `http://localhost:8080`（见 `vite.config.js`），浏览器打开终端提示的地址即可。

## 目录结构

```
campus-order/   前端工程（Vue 3 + Vite）
backend/        后端工程（Spring Boot）
deploy/         部署示例（Nginx、systemd、初始化 SQL、部署脚本）
scripts/        接口冒烟测试脚本
docs/           界面截图与社交预览图
```

## 测试与部署

接口冒烟测试（后端启动后执行）：

```powershell
powershell -ExecutionPolicy Bypass -File scripts/api-smoke.ps1
```

部署步骤：

1. 前端 `npm run build`，把 `dist/` 上传到服务器，Nginx 托管并开启 history 模式回退。
2. 后端 `mvn package` 生成 jar，用 systemd 常驻，数据库口令与 AI 密钥通过 `EnvironmentFile` 注入。
3. Nginx 反向代理 `/api` 到 `127.0.0.1:8080`，后端只监听本机，不直接暴露公网。
4. 示例配置见 `deploy/`，请替换成自己的域名、路径与端口。

## 界面预览

| 顾客端 · 今日菜单 | 顾客端 · 菜品规格 |
| --- | --- |
| ![今日菜单](docs/screenshots/menu.png) | ![菜品规格](docs/screenshots/dish-spec.png) |

| 顾客端 · 购物车与优惠券 | AI 点餐 |
| --- | --- |
| ![购物车](docs/screenshots/cart.png) | ![AI 点餐](docs/screenshots/ai-chat.png) |

![商家经营看板](docs/screenshots/admin-dashboard.png)

## 开源协议

本项目基于 [MIT License](LICENSE) 开源，欢迎学习、引用与二次开发。

## 支持

如果这个项目对你有帮助，欢迎点一个 **Star**，这是我持续维护和输出开源项目的动力。

---

**English Summary**: A full-stack campus food ordering system built with Vue 3, Spring Boot 4 and MySQL. It covers the complete flow from menu browsing, multi-spec dish selection, coupons and payment to kitchen queue management, admin dashboard and an AI ordering assistant. See the sections above for setup and screenshots.
