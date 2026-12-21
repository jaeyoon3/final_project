-- D's guide reads the two TEXT columns on the current filing. Use the immutable
-- published comparison so upgrading a database never calls OpenDART or GMS.
WITH published AS (
    SELECT c.*,
           c.result_json ->> '$.current.summary' AS report_summary,
           JSON_LENGTH(c.result_json, '$.issues') AS issue_count,
           c.result_json ->> '$.assessment' AS assessment,
           -- Published comparisons contain at most three issues, in display order.
           -- CONCAT_WS preserves their text without GROUP_CONCAT's truncation limit.
           NULLIF(CONCAT_WS(CHAR(10),
               c.result_json ->> '$.issues[0].description',
               c.result_json ->> '$.issues[1].description',
               c.result_json ->> '$.issues[2].description'), '') AS change_text
    FROM company_disclosure_comparisons c
    WHERE c.owner_token IS NULL AND c.result_json IS NOT NULL
      AND c.result_json ->> '$.comparisonId' = CAST(c.comparison_id AS CHAR)
      AND c.result_json ->> '$.current.sourceId' = CAST(c.current_source_id AS CHAR)
      AND JSON_TYPE(c.result_json -> '$.current.summary') = 'STRING'
      AND REGEXP_LIKE(c.result_json ->> '$.current.summary', '[^[:space:]]')
      AND JSON_TYPE(c.result_json -> '$.issues') = 'ARRAY'
      AND NOT EXISTS (
          SELECT 1 FROM JSON_TABLE(c.result_json, '$.issues[*]' COLUMNS (
              description JSON PATH '$.description' NULL ON EMPTY
          )) AS issue
          WHERE COALESCE(JSON_TYPE(issue.description), 'NULL') <> 'STRING'
             OR NOT REGEXP_LIKE(JSON_UNQUOTE(issue.description), '[^[:space:]]')
      )
)
UPDATE company_sources s
JOIN published p ON p.company_id = s.company_id AND p.current_source_id = s.source_id
LEFT JOIN company_sources previous ON previous.company_id = p.company_id
    AND previous.source_id = p.previous_source_id AND previous.source_type = 'DART_REPORT'
SET s.summary = p.report_summary, s.change_summary = p.change_text
WHERE s.source_type = 'DART_REPORT' AND s.external_key = p.result_json ->> '$.current.rceptNo'
  AND ((p.assessment = 'BASELINE' AND p.previous_source_id IS NULL AND p.issue_count = 0)
       OR (previous.source_id IS NOT NULL
           AND p.result_json ->> '$.previous.sourceId' = CAST(previous.source_id AS CHAR)
           AND p.result_json ->> '$.previous.rceptNo' = previous.external_key
           AND ((p.assessment = 'NO_VERIFIED_CHANGE' AND p.issue_count = 0)
                OR (p.assessment = 'CHANGES_REPORTED' AND p.issue_count BETWEEN 1 AND 3))))
  AND NOT (BINARY s.summary <=> BINARY p.report_summary
           AND BINARY s.change_summary <=> BINARY p.change_text);
