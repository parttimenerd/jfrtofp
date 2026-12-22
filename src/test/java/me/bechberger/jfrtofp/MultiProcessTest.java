package me.bechberger.jfrtofp;

import me.bechberger.jfrtofp.converter.ConverterConfig;
import me.bechberger.jfrtofp.converter.JFRConverter;
import me.bechberger.jfrtofp.converter.JFRConverter.ProcessInput;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class MultiProcessTest {

    private static final Path SMALL = Path.of("samples/small_profile.jfr");
    private static final Path FIB = Path.of("samples/fib_profile.jfr");

    private static String convert(List<ProcessInput> inputs) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        JFRConverter.convertProcesses(inputs, ConverterConfig.defaults(), out);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String single(Path file) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        JFRConverter.convertPath(file, out);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static List<String> all(String json, String regex) {
        Matcher m = Pattern.compile(regex).matcher(json);
        List<String> out = new ArrayList<>();
        while (m.find()) out.add(m.group(1));
        return out;
    }

    private static double meta(String json, String key) {
        Matcher m = Pattern.compile("\"meta\":\\{.*?\"" + key + "\":([0-9.E]+)").matcher(json);
        assertTrue(m.find(), key);
        return Double.parseDouble(m.group(1));
    }

    @Test
    void oneProcessPerFile() throws Exception {
        String json = convert(List.of(new ProcessInput(SMALL, "orders"), new ProcessInput(FIB, "inventory")));

        // every thread carries its process' pid and name; the profiler groups threads into processes by pid
        Set<String> pids = new LinkedHashSet<>(all(json, "\"processName\":\"[^\"]*\",\"pid\":\"([^\"]+)\""));
        assertEquals(2, pids.size(), "two processes: " + pids);
        assertEquals(Set.of("orders", "inventory"), new LinkedHashSet<>(all(json, "\"processName\":\"([^\"]+)\"")));
        // each process has its main thread (shown as the process track, labelled with the process name)
        assertEquals(List.of("orders", "inventory"), all(json, "\"name\":\"GeckoMain\",\"isMainThread\":true,\"processName\":\"([^\"]+)\""));
        assertTrue(json.contains("\"product\":\"orders + inventory\""));

        // common time base: the profile spans both recordings
        double start = meta(json, "startTime");
        double end = meta(json, "endTime");
        String small = single(SMALL);
        String fib = single(FIB);
        assertEquals(Math.min(meta(small, "startTime"), meta(fib, "startTime")), start);
        assertEquals(Math.max(meta(small, "endTime"), meta(fib, "endTime")), end);

        // the second process' threads follow the first's: its counters point to its own main thread
        List<String> counterThreads = all(json, "\"mainThreadIndex\":(\\d+)");
        assertTrue(counterThreads.contains("0"));
        int threadsOfSmall = all(small, "\"processName\":\"(Parent Process)\"").size();
        assertTrue(counterThreads.contains(String.valueOf(threadsOfSmall)),
            "counter of the second process at thread " + threadsOfSmall + ": " + counterThreads);
        assertEquals(threadsOfSmall + all(fib, "\"processName\":\"(Parent Process)\"").size(),
            all(json, "\"processName\":\"([^\"]+)\"").size());
    }

    @Test
    void samePidGetsDistinctProcesses() throws Exception {
        // containers often run the JVM as pid 1: two recordings with the same pid must stay two processes
        String json = convert(List.of(new ProcessInput(SMALL, "a"), new ProcessInput(SMALL, "b")));
        List<String> pids = new ArrayList<>(new LinkedHashSet<>(all(json, "\"processName\":\"[^\"]*\",\"pid\":\"([^\"]+)\"")));
        assertEquals(2, pids.size(), "distinct pids: " + pids);
        assertEquals(pids.get(0) + "-2", pids.get(1));
    }

    @Test
    void singleFileThroughMultiApiDefaultsToFileName() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        JFRConverter.convertPaths(List.of(SMALL), null, out);
        String json = out.toString(StandardCharsets.UTF_8);
        assertTrue(json.contains("\"processName\":\"small_profile.jfr\""));
    }

    @Test
    void cliConvertsSeveralFiles() throws Exception {
        Path out = java.nio.file.Files.createTempFile("multi", ".json");
        try {
            int rc = new picocli.CommandLine(new Main()).execute(SMALL.toString(), FIB.toString(),
                "--process-name", "orders", "--process-name", "inventory", "-o", out.toString());
            assertEquals(0, rc);
            String json = java.nio.file.Files.readString(out);
            assertTrue(json.contains("\"processName\":\"orders\"") && json.contains("\"processName\":\"inventory\""));
            assertNotEquals(0, new picocli.CommandLine(new Main()).execute(SMALL.toString(), FIB.toString()),
                "several files need --output");
        } finally {
            java.nio.file.Files.deleteIfExists(out);
        }
    }
}
