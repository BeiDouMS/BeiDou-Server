package org.gms.server.maps;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 独立压测客户端。只转发本轮两个临时回环监听端口，远端命令不包含凭据或可插入的脚本。 */
final class SplitLoadProcess {
    private SplitLoadProcess() {}

    static ProcessBuilder builder(int channel, int login, Path classpath, boolean timing, List<String> arguments) {
        String alias = System.getProperty("maple.clientSsh", "");
        String bundle = System.getProperty("maple.clientBundle", "");
        var command = command(channel, login, classpath, timing, arguments, alias, bundle);
        var process = new ProcessBuilder(command);
        process.environment().keySet().removeIf(SplitLoadProcess::databaseVariable);
        return process.redirectErrorStream(true);
    }

    static boolean databaseVariable(String key) {
        String name = key.toUpperCase(Locale.ROOT);
        return name.startsWith("BD_") || name.contains("MYSQL");
    }

    static int decoderCount(String value) {
        int count = Integer.parseInt(value);
        if (count < 1 || count > 32) throw new IllegalArgumentException();
        return count;
    }

    static List<String> command(int channel, int login, Path classpath, boolean timing,
                                List<String> arguments, String alias, String bundle) {
        var command = new ArrayList<String>();
        boolean remote = !alias.isEmpty();
        if (remote) {
            if (!alias.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,60}") || !bundle.isEmpty()
                    || channel == login || login < 1024 || channel < 1024 || login > 65535 || channel > 65535
                    || arguments.stream().anyMatch(s -> !s.matches("-?[0-9]{1,10}|true|false"))) {
                throw new IllegalArgumentException("Expected a trusted SSH alias and isolated login/channel fixture");
            }
            command.addAll(List.of("ssh", "-T", "-o", "ControlPath=none", "-o", "ControlMaster=no",
                    "-o", "ControlPersist=no", "-o", "BatchMode=yes", "-o", "StrictHostKeyChecking=yes",
                    "-o", "ForwardAgent=no", "-o", "ExitOnForwardFailure=yes", "-o", "ConnectTimeout=15",
                    "-o", "ServerAliveInterval=20", "-o", "ServerAliveCountMax=3"));
            for (int port : new int[]{channel, login}) {
                command.add("-R");
                command.add("127.0.0.1:" + port + ":127.0.0.1:" + port);
            }
            command.add(alias);
            command.add("java");
        } else {
            command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
            command.add("-Dmaple.decodeLoops=" + decoderCount(System.getProperty("maple.decodeLoops", "8")));
        }
        command.addAll(List.of("-Xms256m", "-Xmx960m", "-Dmaple.login=" + (login != 0),
                "-Dmaple.preciseDispatch=" + Boolean.getBoolean("maple.preciseDispatch"),
                "-Dmaple.diagnose=" + timing, "-XX:ActiveProcessorCount=10"));
        if (remote) {
            command.addAll(List.of("-jar", "cold083-client.jar"));
        } else if (!bundle.isEmpty()) {
            if (!Files.isRegularFile(Path.of(bundle))) throw new IllegalArgumentException("Missing client bundle");
            command.addAll(List.of("-jar", Path.of(bundle).toAbsolutePath().toString()));
        } else {
            command.addAll(List.of("@" + classpath, EncryptedLoadClient.class.getName()));
        }
        command.addAll(arguments);
        return List.copyOf(command);
    }
}
