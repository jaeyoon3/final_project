-- 012: Tombstones for explicitly deleted PDF originals; preserve historical references.
CREATE TABLE document_deletions (
    document_id BIGINT NOT NULL PRIMARY KEY,
    deleted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (document_id) REFERENCES documents(document_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
