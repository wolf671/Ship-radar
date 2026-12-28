package com.shipradar.ask.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.shipradar.DatabaseTest;
import com.shipradar.ask.api.AskAnswer;
import com.shipradar.ask.application.AskService.NoAnswerException;
import com.shipradar.ask.domain.SqlGuard;
import com.shipradar.language.api.LanguageProvider;
import com.shipradar.language.application.LanguageModel;
import com.shipradar.language.application.LanguageModel.SqlDraft;
import com.shipradar.risk.application.MlScorer.MlUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** Questions on a real database. Only ml is a mock. */
@DatabaseTest
@Transactional
class AskServiceTest {

    @Autowired
    private ReportingDatabase database;

    @Autowired
    private AskLog log;

    @Autowired
    private JdbcClient jdbc;

    private final LanguageModel ml = mock(LanguageModel.class);

    private AskAnswer ask(String sql) {
        when(ml.draftSql(eq("How many?"), contains("reporting.v_risk_flat("), eq(SqlGuard.FUNCTIONS)))
                .thenReturn(new SqlDraft(sql, "The number of ships.", LanguageProvider.ANTHROPIC));
        return new AskService(ml, database, log).ask(" How\n\u0000many? ");
    }

    private String logged() {
        return jdbc.sql("""
                SELECT concat_ws(' | ', operation, changed_by, new_data ->> 'question', new_data ->> 'sql',
                                 new_data ->> 'outcome', new_data ->> 'provider', new_data ->> 'rows')
                FROM audit_log WHERE table_name = 'ask'
                """).query(String.class).single();
    }

    @Test
    void answersWithTheCheckedSqlAndLogsIt() {
        AskAnswer answer = ask("SELECT count(*) AS ships FROM v_port_risk_summary");

        assertThat(answer.question()).isEqualTo("How many?");
        assertThat(answer.sql()).isEqualTo("SELECT count(*) AS ships FROM reporting.v_port_risk_summary");
        assertThat(answer.columns()).containsExactly("ships");
        assertThat(answer.rows()).hasToString("[[13]]");
        assertThat(answer.truncated()).isFalse();
        assertThat(answer.provider()).isEqualTo(LanguageProvider.ANTHROPIC);
        assertThat(logged()).isEqualTo("I | system | How many? | SELECT count(*) AS ships FROM v_port_risk_summary"
                + " | answered | anthropic | 1");
    }

    @Test
    void refusesAndLogsDangerousSql() {
        NoAnswerException e = catchThrowableOfType(NoAnswerException.class, () -> ask("DROP TABLE vessel"));

        assertThat(e.temporary()).isFalse();
        assertThat(e).hasMessageStartingWith("The generated query was refused.");
        assertThat(logged()).startsWith("I | system | How many? | DROP TABLE vessel | rejected: ");
        assertThat(jdbc.sql("SELECT count(*) FROM vessel").query(Integer.class).single()).isEqualTo(12);
    }

    @Test
    void aQueryThatFailsIsLoggedAndHidesTheDetails() {
        NoAnswerException e = catchThrowableOfType(NoAnswerException.class,
                () -> ask("SELECT no_such_column FROM v_risk_flat"));

        assertThat(e).hasMessage("The database could not run the generated query");
        assertThat(logged()).contains("no_such_column", "failed: ");
    }

    @Test
    void withoutSqlTheUserReadsWhy() {
        NoAnswerException e = catchThrowableOfType(NoAnswerException.class, () -> ask(null));

        assertThat(e).hasMessage("The number of ships.");
        assertThat(e.temporary()).isFalse();
        assertThat(logged()).isEqualTo("I | system | How many? | no query | anthropic");
    }

    @Test
    void whileMlIsDownItIsTemporary() {
        when(ml.draftSql(any(), any(), any())).thenThrow(new MlUnavailableException("ml answered 500", false));

        NoAnswerException e = catchThrowableOfType(NoAnswerException.class,
                () -> new AskService(ml, database, log).ask("How many?"));

        assertThat(e.temporary()).isTrue();
        assertThat(logged()).isEqualTo("I | system | How many? | ml unavailable: ml answered 500");
    }
}
