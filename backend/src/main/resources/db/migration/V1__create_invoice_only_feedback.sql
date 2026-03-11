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
