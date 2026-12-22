package com.ssafy.enterprise.company;

import java.io.IOException;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@ConditionalOnProperty(name = "company.report-code")
public class DartReportCommand implements ApplicationRunner {
    private final Environment environment;
    private final DartReportClient client;
    private final DartReportMapper mapper;
    private final TransactionTemplate transactions;

    DartReportCommand(Environment environment, DartReportClient client, DartReportMapper mapper,
                      TransactionTemplate transactions) {
        this.environment = environment;
        this.client = client;
        this.mapper = mapper;
        this.transactions = transactions;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        String code = environment.getRequiredProperty("company.report-code").strip();
        if (!code.matches("[0-9]{8}")) throw new IllegalArgumentException("8자리 법인 고유번호를 입력하세요.");
        Long companyId = mapper.companyId(code);
        if (companyId == null) throw new IllegalStateException("기업 목록에 해당 고유번호가 없습니다.");
        var report = client.fetchLatest(companyId, code)
                .orElseThrow(() -> new IOException("최근 2년 접수일 기준 해당 법인의 사업보고서가 없습니다."));
        var filing = report.filing();
        var stored = transactions.execute(tx -> mapper.saveVerified(report));

        System.out.printf("공시 원문 확인 · corpCode=%s companyId=%d sourceId=%d rceptNo=%s 접수일=%s%n",
                          code, companyId, stored.sourceId(), filing.receipt(), filing.filedOn());
        System.out.printf("보고서명=%s%n공개 원문=%s%nXML=%s DB_UTF8_BYTES=%d DB_SHA256=%s%n",
                          filing.title(), filing.viewer(), report.archiveMember(), stored.utf8Bytes(), stored.digest());
        System.out.printf("본문 위치=%s%n본문 발췌=%s%n", report.heading(), report.excerpt());
    }
}
