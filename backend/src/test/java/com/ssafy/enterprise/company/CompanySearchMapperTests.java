package com.ssafy.enterprise.company;

import java.io.IOException;
import java.sql.SQLException;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
class CompanySearchMapperTests {
    private SqlSession session;
    private CompanyMapper mapper;

    @BeforeEach
    void loadProductionMapper() throws IOException, SQLException {
        // Each session gets a private in-memory database that disappears on close.
        var db = new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:;MODE=MySQL", "sa", "");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), db));
        String resource = "mapper/CompanyMapper.xml";
        try (var xml = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(xml, config, resource, config.getSqlFragments()).parse();
        }
        session = new SqlSessionFactoryBuilder().build(config).openSession();
        mapper = session.getMapper(CompanyMapper.class);
        try (var statement = session.getConnection().createStatement()) {
            statement.execute("""
                    CREATE TABLE companies (
                        company_id BIGINT PRIMARY KEY, name VARCHAR(200), corp_code CHAR(8) UNIQUE,
                        region_code CHAR(2), address VARCHAR(200), industry_code VARCHAR(20), homepage VARCHAR(200)
                    )
                    """);
            statement.execute("""
                    INSERT INTO companies (company_id, name, corp_code, region_code) VALUES
                    (1, '가람산업', '00001234', '11'),
                    (2, '서울000012345전자', '10203040', '26'),
                    (3, '가람산업', '11223344', '11')
                    """);
        }
    }

    @AfterEach
    void closeSession() {
        if (session != null) session.close();
    }

    private void assertResults(CompanyMapper.Filter filter, Long... ids) {
        assertThat(mapper.count(filter)).isEqualTo(ids.length);
        assertThat(mapper.search(filter, 0, 10)).extracting(CompanyMapper.Company::companyId).containsExactly(ids);
        assertThat(mapper.scroll(filter, null, 10)).extracting(CompanyMapper.Company::companyId).containsExactly(ids);
    }

    @Test
    void eightDigitsMatchOnlyTheExactCodeEvenIfANumericNameAlsoMatches() {
        var filter = new CompanyMapper.Filter("00001234", null, null);
        assertResults(filter, 1L);
        assertThat(mapper.scroll(filter, null, 10).getFirst().corpCode()).isEqualTo("00001234");
        assertThat(mapper.scroll(filter, new CompanyMapper.SearchAfter("가람산업", 1), 10)).isEmpty();
        // Eight digits present in a name only must not trigger a fallback name search.
        assertResults(new CompanyMapper.Filter("00012345", null, null));
    }

    @Test
    void partialAndLongerNumbersStillMatchNamesButNeverPartialCodes() {
        assertResults(new CompanyMapper.Filter("0000123", null, null), 2L);
        assertResults(new CompanyMapper.Filter("000012345", null, null), 2L);
        assertResults(new CompanyMapper.Filter("1020304", null, null));
        assertResults(new CompanyMapper.Filter("람산", null, null), 1L, 3L);
    }

    @Test
    void regionFilterAppliesToExactCodeInBothPagingModes() {
        assertResults(new CompanyMapper.Filter("00001234", "11", null), 1L);
        assertResults(new CompanyMapper.Filter("00001234", "26", null));
    }

    @Test
    void abbreviationsAndSpacesMatchOriginalNamesInBothPagingModes() throws SQLException {
        try (var statement = session.getConnection().createStatement()) {
            statement.execute("""
                    INSERT INTO companies (company_id, name, corp_code, region_code) VALUES
                    (4, '삼성에스디에스', '10000004', '11'),
                    (5, '삼성에스디에스', '10000005', '26'),
                    (6, '엘지 씨엔에스', '10000006', '11'),
                    (7, 'Acme Labs', '10000007', '11'),
                    (8, 'LG씨엔에스', '10000008', '11')
                    """);
        }
        for (String keyword : new String[]{"삼성SDS", "삼성sds", "삼성 SDS", "삼성에스디에스", "삼성 에스디에스"}) {
            assertResults(new CompanyMapper.Filter(keyword, null, null), 4L, 5L);
        }
        assertResults(new CompanyMapper.Filter("LG CNS", null, null), 8L, 6L);
        assertResults(new CompanyMapper.Filter("lgcns", null, null), 8L, 6L);
        assertResults(new CompanyMapper.Filter("acmelabs", null, null), 7L);
        assertResults(new CompanyMapper.Filter("삼성SDS", "26", null), 5L);
        var filter = new CompanyMapper.Filter("삼성SDS", null, null);
        var first = mapper.scroll(filter, null, 1).getFirst();
        assertThat(first.companyId()).isEqualTo(4L);
        assertThat(mapper.scroll(filter, new CompanyMapper.SearchAfter(first.name(), first.companyId()), 10))
                .extracting(CompanyMapper.Company::companyId).containsExactly(5L);
    }
}
