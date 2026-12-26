package com.shipradar.report.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CsvTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "EVER GIVEN|EVER GIVEN",
        "A, B|\"A, B\"",
        "THE \"X\"|\"THE \"\"X\"\"\"",
        "=1+1|'=1+1",
        "=HYPERLINK(\"http://x\",\"y\")|\"'=HYPERLINK(\"\"http://x\"\",\"\"y\"\")\"",
        "+1|'+1", "-1|'-1", "@SUM(A1)|'@SUM(A1)",
        "``|``"
    })
    void quotesTextAndDisarmsFormulas(String value, String cell) {
        assertThat(Csv.text(value)).isEqualTo(cell);
    }
}
