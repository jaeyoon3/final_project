-- Optional minimal company directory. Use only in a dedicated local schema
-- after applying the project migrations. No credentials, filings or members.
INSERT INTO companies (corp_code, name)
SELECT seed.corp_code, seed.name
FROM (
  SELECT '00126380' AS corp_code, '삼성전자' AS name
  UNION ALL SELECT '00164779', 'SK하이닉스'
  UNION ALL SELECT '00266961', 'NAVER'
) AS seed
WHERE NOT EXISTS (
  SELECT 1 FROM companies AS c WHERE c.corp_code = seed.corp_code
);
