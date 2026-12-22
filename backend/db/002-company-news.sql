-- 제출본 README의 F12·F15 뉴스 스키마. 수집기는 후속 기능이다.
CREATE TABLE news_article (
    article_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    source_key VARCHAR(255) NOT NULL,
    source_url TEXT NOT NULL,
    title VARCHAR(300) NOT NULL,
    published_at DATETIME,
    fetched_at DATETIME NOT NULL,
    company_id BIGINT,
    UNIQUE KEY uq_news_source (source_key),
    CONSTRAINT fk_news_company FOREIGN KEY (company_id)
        REFERENCES companies (company_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
