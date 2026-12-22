package me.bechberger.jfrtofp;

import me.bechberger.jfrtofp.converter.JFRConverter;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.zip.GZIPOutputStream;

@Command(
    name = "jfrtofp",
    mixinStandardHelpOptions = true,
    description = "Converting JFR files to Firefox Profiler profiles"
)
public class Main implements Callable<Integer> {

    @Parameters(arity = "1..*", paramLabel = "FILE",
        description = "The JFR or CJFR file to convert; several files (e.g. of different JVMs over the same time)"
            + " become one profile with one process per file")
    List<Path> files;

    @Option(names = {"--process-name"}, paramLabel = "NAME",
        description = "Name of the process of the n-th file (repeatable, in file order; default: the file name)")
    List<String> processNames = new ArrayList<>();

    @Option(names = {"-o", "--output"}, description = "The output file (.json or .json.gz)")
    Path output;

    @Override
    public Integer call() throws Exception {
        if (output != null
                && !output.toString().endsWith(".json")
                && !output.toString().endsWith(".json.gz")) {
            System.out.println("Output file must end with .json or .json.gz");
            return 1;
        }
        if (processNames.size() > files.size()) {
            System.out.println("More process names (" + processNames.size() + ") than files (" + files.size() + ")");
            return 1;
        }
        if (files.size() > 1 && output == null) {
            System.out.println("Converting several files requires --output");
            return 1;
        }
        Path file = files.get(0);
        String src = file.toString();
        Path outputFile = output != null ? output
                : Path.of(src.replace(".jfr", ".json.gz").replace(".cjfr", ".json.gz"));

        long t0 = System.currentTimeMillis();
        try (OutputStream raw = Files.newOutputStream(outputFile)) {
            if (outputFile.getFileName().toString().endsWith(".json")) {
                convert(raw);
            } else {
                try (GZIPOutputStream gz = new GZIPOutputStream(raw)) {
                    convert(gz);
                }
            }
        }
        System.err.println("Took " + (System.currentTimeMillis() - t0) + " ms");
        return 0;
    }

    private void convert(OutputStream out) throws Exception {
        if (files.size() == 1 && processNames.isEmpty()) {
            JFRConverter.convertPath(files.get(0), out);
            return;
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            names.add(i < processNames.size() ? processNames.get(i) : null);
        }
        JFRConverter.convertPaths(files, names, out);
    }

    public static void main(String[] args) {
        System.exit(new CommandLine(new Main()).execute(args));
    }
}
