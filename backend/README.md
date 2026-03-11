# Invoice-GRN API (Java)

前后端分离的 Invoice vs GRN 对账项目。

## 技术栈
- 后端：Java 8, Spring Boot 2.7.x, MyBatis
- 前端：React + Vite（`../frontend/`）
- 数据库：MySQL（本地）
- 文档：Spring REST Docs + Asciidoctor

## 目录说明（核心）
- `src/main/java`：后端代码
- `src/main/resources`：后端配置、SQL migration、MyBatis XML
- `frontend`：前端工程（WebStorm 打开）
- `doc/asciidoc`：REST Docs 文档源
- `testdata`：测试图片与结果数据（已重分类）
- `exports`：运行期导出数据（expected/feedback/original）

## 环境依赖
- JDK 8+
- Maven 3.8+
- Node.js 18+（前端）
- MySQL 8.0+

## 本地数据库配置
当前使用 `src/main/resources/application.yml`：
- host: `127.0.0.1`
- db: `invoice_db`
- user: `root`
- password: 通过环境变量 `MYSQL_PASSWORD` 设置（不写入仓库）

### 建库建表 SQL
```sql
CREATE DATABASE IF NOT EXISTS invoice_db
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;
USE invoice_db;

CREATE TABLE IF NOT EXISTS invoice_only_feedback (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  folder VARCHAR(64) NOT NULL,
  filename VARCHAR(255) NOT NULL,
  rating VARCHAR(16) NOT NULL,
  comment VARCHAR(2000),
  total_ms BIGINT,
  total_tokens BIGINT,
  ocr_engine VARCHAR(64) NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_invoice_only_feedback_created_at ON invoice_only_feedback(created_at);
CREATE INDEX idx_invoice_only_feedback_filename ON invoice_only_feedback(filename);

CREATE TABLE IF NOT EXISTS invoice_only_expected (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  folder VARCHAR(64) NOT NULL,
  filename VARCHAR(255) NOT NULL,
  expected_json LONGTEXT,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_invoice_only_expected_folder_filename (folder, filename)
);
```

## 启动方式
### 后端（IDEA）
运行 `InvoiceRnApplication`，默认：`http://localhost:8080`

或命令行：
```bash
mvn spring-boot:run
```

### 前端（WebStorm）
打开 `frontend/` 后执行：
```bash
npm install
npm run dev
```
访问：`http://localhost:5173`

Vite 代理：`/api -> http://localhost:8080`

可选脚本：
```bash
npm run check:backend
npm run dev:strict
```

## 接口清单（当前保留）
- `POST /api/compare-text`
- `POST /api/compare-zeemart`
- `POST /api/compare`
- `POST /api/compare-tesseract`
- `POST /api/compare-model`
- `POST /api/compare-textract`
- `POST /api/benchmark-models`
- `POST /api/extract-fields`
- `GET /api/invoice-only/folders`
- `GET /api/invoice-only/samples`
- `GET /api/invoice-only/image/{filename}`
- `GET /api/invoice-only/expected/{filename}`
- `POST /api/invoice-only/expected/{filename}`
- `POST /api/invoice-only/run-qwen/{filename}`
- `POST /api/invoice-only/feedback/{filename}`

## 数据写入说明
- feedback：MySQL + JSONL 双写
- expected：MySQL + 文件 双写

## 接口文档（REST Docs）
生成：
```bash
mvn clean test prepare-package
```
查看：
- `target/generated-docs/index.html`
- `target/generated-snippets/`

