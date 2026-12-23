-- A committed header marks a fully collected past KST day, including a verified empty day.
-- checked_at is the fetch start in UTC so a slower refresh cannot replace newer data.
CREATE TABLE disclosure_days (
    receipt_date DATE NOT NULL,
    filing_count INT UNSIGNED NOT NULL,
    checked_at DATETIME(6) NOT NULL,
    version CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (receipt_date),
    CONSTRAINT ck_disclosure_day_count CHECK (filing_count <= 10000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

-- One current snapshot per day. Keep the name and order supplied by DART even
-- if the company directory has changed or has not imported the corporation yet.
CREATE TABLE disclosure_day_items (
    receipt_date DATE NOT NULL,
    position_no INT UNSIGNED NOT NULL,
    rcept_no CHAR(14) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    corp_code CHAR(8) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    company_name VARCHAR(300) NOT NULL,
    report_title VARCHAR(1000) NOT NULL,
    PRIMARY KEY (receipt_date, position_no),
    UNIQUE KEY uq_day_item_receipt (rcept_no),
    KEY ix_day_item_corp_date (corp_code, receipt_date),
    CONSTRAINT fk_day_item_day FOREIGN KEY (receipt_date) REFERENCES disclosure_days (receipt_date)
        ON DELETE CASCADE,
    CONSTRAINT ck_day_item_position CHECK (position_no BETWEEN 1 AND 10000),
    CONSTRAINT ck_day_item_receipt CHECK (REGEXP_LIKE(rcept_no, '^[0-9]{14}$', 'c')),
    CONSTRAINT ck_day_item_corp CHECK (REGEXP_LIKE(corp_code, '^[0-9]{8}$', 'c')),
    CONSTRAINT ck_day_item_name CHECK (CHAR_LENGTH(TRIM(company_name)) > 0),
    CONSTRAINT ck_day_item_title CHECK (CHAR_LENGTH(TRIM(report_title)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
