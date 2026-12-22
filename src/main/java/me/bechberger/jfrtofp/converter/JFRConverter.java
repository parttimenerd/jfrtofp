package me.bechberger.jfrtofp.converter;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Public entry point for JFR/CJFR → Firefox Profiler JSON conversion.
 * Used by the jfrtofp CLI and the WASM shims.
 */
public final class JFRConverter {

    private JFRConverter() {}

    /**
     * Convert raw JFR or CJFR bytes to Firefox Profiler JSON written to {@code out}.
     *
     * @param bytes     raw bytes of the JFR or CJFR file
     * @param extension ".jfr" or ".cjfr" — determines the parser used
     * @param out       stream to write uncompressed JSON to
     */
    public static void convert(byte[] bytes, String extension, OutputStream out)
            throws Exception {
        Path tmp = Files.createTempFile("jfrtofp-", extension);
        try {
            Files.write(tmp, bytes);
            convertPath(tmp, out);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /**
     * Convert a JFR or CJFR file at {@code path} to Firefox Profiler JSON using the given config.
     */
    public static void convert(Path path, ConverterConfig config, OutputStream out) throws Exception {
        String name = path.getFileName().toString();
        if (name.endsWith(".cjfr")) {
            CJFRConvert.convert(path, config, out);
        } else {
            JFRConvert.convert(path, config, out);
        }
    }

    /**
     * Convert a JFR or CJFR file at {@code path} to Firefox Profiler JSON with default config.
     */
    public static void convertPath(Path path, OutputStream out) throws Exception {
        convert(path, ConverterConfig.defaults(), out);
    }

    /**
     * One JFR or CJFR file of a multi-process profile.
     *
     * @param path the recording
     * @param name the process' name in the profiler (e.g. the pod or service name); null: the file name
     */
    public record ProcessInput(Path path, String name) {
        public ProcessInput {
            if (path == null) throw new IllegalArgumentException("path is null");
        }

        String nameOrFileName() {
            return name != null && !name.isBlank() ? name : path.getFileName().toString();
        }
    }

    /**
     * Convert several JFR or CJFR files, e.g. of different JVMs recorded over the same time, into one Firefox
     * Profiler profile with one process per file. All timestamps stay absolute (epoch based), so the processes share
     * the timeline; each process gets the pid of its recording (made unique if two recordings have the same pid) and
     * the given name.
     */
    public static void convertProcesses(List<ProcessInput> inputs, ConverterConfig config, OutputStream out)
            throws Exception {
        if (inputs.isEmpty()) throw new IllegalArgumentException("no input files");
        List<Processor> procs = new ArrayList<>();
        for (ProcessInput in : inputs) {
            Processor shareWith = procs.isEmpty() ? null : procs.get(0);
            String name = in.nameOrFileName();
            procs.add(in.path().getFileName().toString().endsWith(".cjfr")
                    ? CJFRConvert.process(in.path(), config, shareWith, name)
                    : JFRConvert.process(in.path(), config, shareWith, name));
        }
        JsonWriter w = new JsonWriter(1 << 20);
        Processor.writeProfile(w, procs);
        out.write(w.toJson().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * {@link #convertProcesses} with default config, with only JDK types in the signature (for callers that load
     * jfrtofp in a separate class loader).
     *
     * @param names one process name per path, or null to use the file names
     */
    public static void convertPaths(List<Path> paths, List<String> names, OutputStream out) throws Exception {
        if (names != null && names.size() != paths.size()) {
            throw new IllegalArgumentException(paths.size() + " paths but " + names.size() + " names");
        }
        List<ProcessInput> inputs = new ArrayList<>();
        for (int i = 0; i < paths.size(); i++) {
            inputs.add(new ProcessInput(paths.get(i), names != null ? names.get(i) : null));
        }
        convertProcesses(inputs, ConverterConfig.defaults(), out);
    }
}
