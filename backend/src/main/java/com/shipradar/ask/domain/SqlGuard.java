package com.shipradar.ask.domain;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.AnalyticExpression;
import net.sf.jsqlparser.expression.CastExpression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.arithmetic.Concat;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.AllTableColumns;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.WithItem;

/**
 * Decides whether generated SQL may run. It walks the whole parsed query and accepts only what is on its lists, so
 * syntax that nobody thought of is refused. The database role is the second line of defence, see docs/SECURITY.md.
 */
public final class SqlGuard {

    public static final String SCHEMA = "reporting";
    public static final List<String> VIEWS = List.of("v_risk_flat", "v_port_risk_summary", "v_congestion_trend",
            "v_delay_by_route", "v_vessel_latest", "v_score_history_daily",
            "v_eta_accuracy");
    /** None of them reads other data, waits, changes a setting or makes long texts out of short ones. */
    public static final List<String> FUNCTIONS = List.of("count", "sum", "avg", "min", "max", "stddev", "percentile_cont",
            "percentile_disc", "bool_and", "bool_or", "round", "floor", "ceil", "abs", "coalesce", "nullif", "greatest",
            "least", "lower", "upper", "length", "initcap", "date_trunc", "date_part", "to_char", "age", "now", "rank",
            "dense_rank", "row_number", "lag", "lead", "first_value", "last_value");

    static final int MAX_LENGTH = 4000;
    private static final int MAX_PARENTHESES = 20;
    private static final int MAX_DEPTH = 200;
    /** A few joined texts are fine. Many of them, repeated in several WITH parts, would grow without limit. */
    private static final int MAX_CONCATS = 10;
    private static final int PARSER_TIMEOUT_MS = 2000;

    /**
     * Comments, further statements, escapes, dollar quotes, parameters and brackets, even inside texts. The parser drops
     * some of them silently: of "SELECT 1; DROP TABLE x" it returns only the first part.
     */
    private static final Pattern FORBIDDEN_TEXT = Pattern.compile("--|/\\*|\\*/|[;\\\\$`#@?{}\\[\\]]|[\\p{Cc}&&[^\\r\\n\\t]]");
    private static final Pattern NAME = Pattern.compile("[a-z_][a-z0-9_]{0,62}");
    /** Operators, aliases and other parts that the parser keeps as text. A parenthesis could hide a call. */
    private static final Pattern RAW_TEXT = Pattern.compile("[\\p{L}\\p{N}_ .%<>=!|+*/-]{0,63}|\"[^\"()]{1,63}\"");
    /** The parser keeps the quotes of an interval or date. */
    private static final Pattern QUOTED_TIME = Pattern.compile("'[A-Za-z0-9 .:+-]{0,40}'");
    private static final Pattern TYPE = Pattern.compile("(text|varchar|integer|int|bigint|numeric|double precision|real"
            + "|boolean|date|timestamp|timestamptz|time|interval)( ?\\(\\d{1,3}(, ?\\d{1,2})?\\))?");
    /** Names that PostgreSQL reads as function calls. */
    private static final Set<String> SPECIAL_COLUMNS = Set.of("current_user", "session_user", "user", "current_role",
            "system_user", "current_catalog", "current_schema");
    private static final Set<String> ANY = Set.of("any", "some", "all");

    /** Parts of a query, by the class that the parser uses for them. */
    private static final Set<String> PARTS = Set.of("PlainSelect", "ParenthesedSelect", "SelectItem", "AllColumns",
            "Distinct", "Alias", "Join", "GroupByElement", "OrderByElement", "Limit", "Offset", "Fetch", "WithItem",
            "ExpressionList", "ParenthesedExpressionList", "ParenthesedFromItem",
            "AndExpression", "OrExpression", "NotExpression", "EqualsTo", "NotEqualsTo", "GreaterThan",
            "GreaterThanEquals", "MinorThan", "MinorThanEquals", "Between", "InExpression", "ExistsExpression",
            "IsNullExpression", "IsBooleanExpression", "IsDistinctExpression", "LikeExpression", "CaseExpression",
            "WhenClause", "Addition", "Subtraction", "Multiplication", "Division", "Modulo", "Concat",
            "SignedExpression", "Function", "AnalyticExpression", "WindowDefinition", "WindowElement", "WindowOffset",
            "WindowRange", "OrderByClause", "PartitionByClause", "FilterOverImpl", "CastExpression",
            "ExtractExpression", "IntervalExpression", "IntervalQualifier", "DateTimeLiteralExpression",
            "DateUnitExpression", "TimeKeyExpression", "TimezoneExpression", "LongValue", "DoubleValue", "StringValue",
            "BooleanValue", "NullValue");
    /** Keywords that the parser keeps as enums. ForMode (FOR UPDATE) is not one of them. */
    private static final Set<String> KEYWORDS = Set.of("EmitMode", "NullOrdering", "KeyWord", "AnalyticType", "Type",
            "DateTime", "DateUnit");

    /**
     * @param sql written again from the parsed query, so that nothing the parser overlooked reaches the database
     * @param views the views it reads, without schema
     */
    public record SafeQuery(String sql, Set<String> views) {
    }

    /** The message is for people and holds no part of the SQL. */
    public static class RejectedSqlException extends RuntimeException {
        RejectedSqlException(String message) {
            super(message);
        }
    }

    private final Set<String> withNames = new HashSet<>();
    private final Set<String> usedViews = new TreeSet<>();
    private int concats;

    private SqlGuard() {
    }

    public static SafeQuery check(String sql) throws RejectedSqlException {
        checkText(sql);
        SqlGuard guard = new SqlGuard();
        if (!(parse(sql) instanceof PlainSelect select)) {
            throw new RejectedSqlException("Only a single plain SELECT is allowed");
        }
        guard.checkQuery(select);
        String clean = select.toString();
        // A text that changes when it is read again means that the parser and its output disagree
        if (!parse(clean).toString().equals(clean)) {
            throw new RejectedSqlException("The query is ambiguous");
        }
        return new SafeQuery(clean, guard.usedViews);
    }

    private static void checkText(String sql) {
        if (sql.isBlank() || sql.length() > MAX_LENGTH) {
            throw new RejectedSqlException("The query is empty or too long");
        }
        if (FORBIDDEN_TEXT.matcher(sql).find()) {
            throw new RejectedSqlException("Comments, semicolons and special characters are not allowed");
        }
        int open = 0;
        for (int i = 0; i < sql.length(); i++) {
            open += sql.charAt(i) == '(' ? 1 : sql.charAt(i) == ')' ? -1 : 0;
            if (open > MAX_PARENTHESES) {
                throw new RejectedSqlException("The query is nested too deeply");
            }
        }
    }

    private static Statement parse(String sql) {
        try {
            return CCJSqlParserUtil.parse(sql, parser -> parser.withTimeOut(PARSER_TIMEOUT_MS));
        } catch (JSQLParserException e) {
            throw new RejectedSqlException("The query is not valid SQL");
        }
    }

    private void checkQuery(PlainSelect select) {
        List<WithItem<?>> with = select.getWithItemsList() == null ? List.of() : select.getWithItemsList();
        for (WithItem<?> item : with) {
            String name = item.getAliasName();
            // Its own name is not known yet inside it: there, the name would mean a real table
            if (item.isRecursive() || name == null || !NAME.matcher(name).matches() || VIEWS.contains(name)) {
                throw new RejectedSqlException("This WITH clause is not allowed");
            }
            walk(item, 0);
            withNames.add(name);
        }
        select.setWithItemsList(null);
        walk(select, 0);
        select.setWithItemsList(with.isEmpty() ? null : new ArrayList<>(with));
        if (usedViews.isEmpty()) {
            throw new RejectedSqlException("The query must read one of the reporting views");
        }
    }

    private void walk(Object node, int depth) {
        if (depth > MAX_DEPTH) {
            throw new RejectedSqlException("The query is nested too deeply");
        }
        switch (node) {
            case null -> { }
            case Boolean _, Number _ -> { }
            case String text -> require(RAW_TEXT.matcher(text).matches(), "a part");
            case Enum<?> keyword -> require(KEYWORDS.contains(keyword.getDeclaringClass().getSimpleName()),
                    keyword.toString());
            case Table table -> checkTable(table, depth);
            // The table in front of a column is an alias or a view that FROM must name as well
            case Column column -> checkColumn(column);
            case AllTableColumns columns -> require(RAW_TEXT.matcher(columns.toString()).matches(), "a column");
            case StringValue text -> require(text.getPrefix() == null && "'".equals(text.getQuoteStr()), "a text");
            case CastExpression cast -> {
                require(TYPE.matcher(cast.getColDataType().toString().toLowerCase(Locale.ROOT)).matches(), "a type");
                walk(cast.getLeftExpression(), depth + 1);
            }
            default -> walkPart(node, depth);
        }
    }

    private void walkPart(Object node, int depth) {
        String name = node.getClass().getSimpleName();
        if (node instanceof Collection<?> items && !name.endsWith("ExpressionList")) {
            items.forEach(item -> walk(item, depth + 1));
            return;
        }
        require(node.getClass().getName().startsWith("net.sf.jsqlparser.") && PARTS.contains(name), name);
        switch (node) {
            case Function function -> checkFunction(function.getName(), true);
            case AnalyticExpression function -> checkFunction(function.getName(), false);
            case Concat _ -> require(++concats <= MAX_CONCATS, "joining so many texts");
            case PlainSelect select -> require(select.getIntoTables() == null, "INTO");
            default -> { }
        }
        if (node instanceof Select select && !(node instanceof WithItem<?>)) {
            // Names from an inner WITH would be valid only there
            require(select.getWithItemsList() == null, "WITH inside a subquery");
        }
        if (node instanceof Collection<?> items) {
            items.forEach(item -> walk(item, depth + 1));
        }
        for (Class<?> type = node.getClass(); type.getName().startsWith("net.sf."); type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                walkField(node, field, depth);
            }
        }
    }

    private void walkField(Object node, Field field, int depth) {
        // "node" points to the tokens of the parser, not to a part of the query
        if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive() || field.getName().equals("node")) {
            return;
        }
        Object value;
        try {
            field.setAccessible(true);
            value = field.get(node);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        if (value instanceof String text && text.startsWith("'")) {
            require(QUOTED_TIME.matcher(text).matches(), "a date or interval");
        } else {
            walk(value, depth + 1);
        }
    }

    private void checkTable(Table table, int depth) {
        String name = table.getFullyQualifiedName().toLowerCase(Locale.ROOT);
        String view = name.startsWith(SCHEMA + ".") ? name.substring(SCHEMA.length() + 1) : name;
        if (VIEWS.contains(view)) {
            usedViews.add(view);
            table.setSchemaName(SCHEMA);
        } else if (!withNames.contains(name)) {
            throw new RejectedSqlException("Only these views can be read: " + String.join(", ", VIEWS));
        }
        require(table.getPivot() == null && table.getUnPivot() == null && table.getSampleClause() == null
                && table.getIndexHint() == null && table.getSqlServerHints() == null, "a table option");
        walk(table.getAlias(), depth + 1);
    }

    private static void checkColumn(Column column) {
        String name = column.getFullyQualifiedName();
        require(RAW_TEXT.matcher(name).matches() || name.matches("[a-z0-9_]{1,63}\\.\"[^\"()]{1,63}\""), "a column");
        require(!SPECIAL_COLUMNS.contains(name.toLowerCase(Locale.ROOT)), name);
    }

    private static void checkFunction(String name, boolean plain) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        require(FUNCTIONS.contains(lower) || plain && ANY.contains(lower), "the function " + lower);
    }

    private static void require(boolean allowed, String what) {
        if (!allowed) {
            throw new RejectedSqlException("The query uses something that is not allowed: " + what);
        }
    }
}
