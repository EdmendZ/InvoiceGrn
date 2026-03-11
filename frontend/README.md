# Frontend (React + Vite)

前端项目目录（建议用 WebStorm 打开）。

## 页面
- `/`：对账与字段抽取
- `/benchmark`：多模型对比
- `/invoice-only-review`：样本复核

## 开发
```bash
cd frontend
npm install
npm run dev
```
访问：`http://localhost:5173`

## 联调方式
- 先启动后端（IDEA）：`InvoiceRnApplication`（`http://localhost:8080`）
- 再启动前端（WebStorm）：`npm run dev`

辅助脚本：
```bash
npm run check:backend
npm run dev:strict
```

WebStorm 运行配置：`.run/frontend-dev.xml`

## 构建
```bash
npm run build
npm run preview
```

## 代理
开发环境代理：`/api/* -> http://localhost:8080`
配置文件：`vite.config.js`

## 代码结构
- `src/pages/*`：页面
- `src/lib/api.js`：统一请求与错误处理
- `src/lib/ocr.js`：OCR 文本格式化
- `src/components/NavBar.jsx`：导航
