# jfrtofp
![Sonatype Nexus (Snapshots)](https://img.shields.io/nexus/s/me.bechberger/jfrtofp?server=https%3A%2F%2Fs01.oss.sonatype.org)

JFR to [Firefox Profiler](https://profiler.firefox.com) converter for JDK 11+.

*This is in alpha state, it does not work with really large JFR files and might still have bugs.*

It works best with this custom [Firefox Profiler fork](https://github.com/parttimenerd/firefox-profiler/tree/jfrtofp)
which includes many of our own PRs which are not yet upstream (and might be less stable).

## Web-based alternative (no JVM required)

If you don't need the CLI/server workflow, the [hosted Firefox Profiler fork](https://parttimenerd.github.io/firefox-profiler/)
includes an in-browser JFR converter — drag and drop a `.jfr` file into the page and
view it directly. The conversion runs locally in WebAssembly (built on
[Jaroslav Bachorik](https://github.com/jbachorik)'s [jafar](https://github.com/btraceio/jafar)
parser, compiled via [GraalVM Web Image](https://www.graalvm.org/latest/reference-manual/web-image/));
no file leaves your machine and no Java/JVM is needed locally.

For batch conversion, integration into another tool, or large recordings where
the in-browser converter is too slow, keep using `jfrtofp` / `jfrtofp-server` below.

## Memory requirements

Output-side memory is bounded by the streaming spiller (`--spill-dir` for the
temp directory). Input-side memory is governed by the underlying
[jafar](https://github.com/btraceio/jafar) parser, which buffers per-chunk
constant pools while deserializing events.

Rough guidance:

| JFR size | Recommended `-Xmx` |
|---|---|
| ≤ 100 MB | 1 GB |
| 100-200 MB | 2 GB |
| 200 MB+ of GC-detail-heavy events (e.g. `jdk.G1HeapRegionTypeChange`, `jdk.GCPhaseParallel`) | 4 GB |

GC-detail-heavy recordings are the worst case because each event carries a
nested payload that the parser materializes before our handler sees it.
Filtering with `--exclude-event` does *not* lower input-side heap (the events
are already deserialized when filtering happens). Use `jfr disassemble` /
`jfr summary` first if you suspect a recording is dominated by one noisy event.

## Basic Usage

We recommend using the [jfrtofp-server](https://github.com/parttimenerd/jfrtofp-server) which includes a
custom Firefox Profiler distribution with the converter and a webserver which serves both.

If you really want to use it directly, download the latest `jfrtofp-all.jar` release 
and simply pass the JFR file as its first argument:

```sh
  java -jar jfrtofp-all.jar samples/small_profile.jfr
```

This will produce a `samples/small_profile.json.gz` file, you can customize the output file
by passing the `--output <file>` option.

### Several JVMs in one profile

Pass several JFR files to get one profile with one process per file, e.g. two services
recorded over the same time range, shown side by side on a common timeline
(the recordings' absolute timestamps are kept):

```sh
  java -jar jfrtofp-all.jar orders.jfr inventory.jfr \
       --process-name orders --process-name inventory -o orders-inventory.json.gz
```

Each process is named after its `--process-name` (in file order, default: the file name)
and keeps the pid of its recording; recordings with the same pid (e.g. pid 1 in containers)
get distinct pids. As a library: `JFRConverter.convertProcesses(List<ProcessInput>, config, out)`
or `JFRConverter.convertPaths(List<Path>, List<String> names, out)`.

There is the possibility to produce [Speedscope](https://www.speedscope.app/) files as well, by passing the "--mode speedscope" option:

```sh
  java -jar jfrtofp-all.jar samples/small_profile.jfr --mode speedscope
```

This will produce a `samples/small_profile.json.gz` file. 
But this is considered experimental and not the main focus of this project.

## Run from Source

```sh
  git clone https://github.com/parttimenerd/jfrtofp.git
  cd jfrtofp
  ./gradlew run --args="samples/small_profile.jfr"
```

## Usage as a Library
```groovy
dependencies {
    implementation 'com.github.parttimenerd:jfrtofp:0.0.5-SNAPSHOT'
}

repositories {
    maven {
        url = "https://central.sonatype.com/repository/maven-snapshots/"
    }
}
```

## License
MIT, Copyright 2023 SAP SE or an SAP affiliate company, Johannes Bechberger
and jfrtofp contributors


*This project is a prototype of the [SapMachine](https://sapmachine.io) team
at [SAP SE](https://sap.com)*
