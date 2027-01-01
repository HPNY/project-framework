package com.hpny.framework.core.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvUtilsTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripsQuotesEmbeddedCommasCrlfAndEmptyRows() throws IOException {
        List<List<String>> rows = Arrays.asList(
                Arrays.asList("id", "name", "remark"),
                Arrays.asList("1", "Alice", "says \"hi\", ok"),
                Arrays.asList("2", "Bob", "line1\r\nline2"),
                Arrays.asList("3", "", ""),
                Collections.emptyList(),
                Collections.singletonList(""));
        Path file = tempDir.resolve("out/export.csv");

        CsvUtils.write(file, rows);

        assertEquals(rows, CsvUtils.read(file));
        String raw = Files.readString(file);
        assertTrue(raw.contains("\"says \"\"hi\"\", ok\""), raw);
        assertTrue(raw.contains("\"line1\r\nline2\""), raw);
        assertTrue(raw.endsWith("\"\"\r\n"), raw);
        assertTrue(raw.contains("\r\n"), raw);
    }

    @Test
    void writesCrlfRecordSeparatorAndNullAsEmptyField() throws IOException {
        java.io.StringWriter writer = new java.io.StringWriter();
        CsvUtils.write(writer, Collections.singletonList(Arrays.asList("a", null, "c")));

        assertEquals("a,,c\r\n", writer.toString());
    }

    @Test
    void writesSingleNullFieldAsQuotedEmptyFieldInsteadOfBlankLine() throws IOException {
        List<String> nullFieldRow = Collections.<String>singletonList(null);
        java.io.StringWriter writer = new java.io.StringWriter();

        CsvUtils.write(writer, Collections.singletonList(nullFieldRow));

        assertEquals("\"\"\r\n", writer.toString());
        assertEquals(Collections.singletonList(Collections.singletonList("")),
                CsvUtils.read(new StringReader(writer.toString())));
    }

    @Test
    void distinguishesEmptyRowFromSingleEmptyOrNullFieldAfterRoundTrip() throws IOException {
        List<String> nullFieldRow = Collections.<String>singletonList(null);
        List<List<String>> rows = Arrays.<List<String>>asList(
                Collections.emptyList(),
                Collections.singletonList(""),
                nullFieldRow,
                Collections.emptyList());
        java.io.StringWriter writer = new java.io.StringWriter();

        CsvUtils.write(writer, rows);

        List<List<String>> expected = Arrays.<List<String>>asList(
                Collections.emptyList(),
                Collections.singletonList(""),
                Collections.singletonList(""),
                Collections.emptyList());
        assertEquals(expected, CsvUtils.read(new StringReader(writer.toString())));
    }

    @Test
    void readsTrailingEmptyFieldsEscapedQuotesAndEmptyInput() throws IOException {
        assertEquals(Arrays.asList(Arrays.asList("a", ""), Arrays.asList("", "")),
                CsvUtils.read(new StringReader("a,\r\n,\r\n")));
        assertEquals(Collections.singletonList(Collections.singletonList("a\"b")),
                CsvUtils.read(new StringReader("\"a\"\"b\"")));
        assertTrue(CsvUtils.read(new StringReader("")).isEmpty());
    }

    @Test
    void readsLfCrAndBom() throws IOException {
        List<List<String>> rows = CsvUtils.read(new StringReader("\uFEFFa,b\n1,2\r3,4"));

        assertEquals(Arrays.asList(
                Arrays.asList("a", "b"),
                Arrays.asList("1", "2"),
                Arrays.asList("3", "4")), rows);
    }

    @Test
    void rejectsUnclosedQuote() {
        IOException error = assertThrows(IOException.class,
                () -> CsvUtils.read(new StringReader("\"a,b")));
        assertTrue(error.getMessage().contains("引号未闭合"));
    }

    @Test
    void rejectsUnclosedQuoteEvenAfterContentAndNewlines() {
        assertThrows(IOException.class, () -> CsvUtils.read(new StringReader("x,\"line1\nline2")));
    }

    @Test
    void streamingReadVisitsEachRow() throws IOException {
        Path file = tempDir.resolve("stream.csv");
        CsvUtils.write(file, Arrays.asList(
                Arrays.asList("h1", "h2"),
                Arrays.asList("v1", "v2"),
                Arrays.asList("multi", "line1\nline2")));
        List<String> firstCells = new ArrayList<>();

        CsvUtils.read(file, row -> firstCells.add(row.get(0)));

        assertEquals(Arrays.asList("h1", "v1", "multi"), firstCells);
    }
}
