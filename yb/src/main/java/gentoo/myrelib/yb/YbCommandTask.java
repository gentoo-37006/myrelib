package gentoo.myrelib.yb;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.options.Option;
import org.gradle.process.ExecOperations;
import org.gradle.process.ExecSpec;
import org.gradle.work.DisableCachingByDefault;

import javax.inject.Inject;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@DisableCachingByDefault(because = "YB commands use an external device or local settings.")
public abstract class YbCommandTask extends DefaultTask {
    @Inject
    protected abstract ExecOperations getExecOperations();

    @Internal
    public abstract DirectoryProperty getProjectDirectory();

    @TaskAction
    public final void runYb() throws IOException {
        Path project = getProjectDirectory().get().getAsFile().toPath();
        Path launcher = GenerateYbRunConfigurations.installLauncher(project);
        Path javaHome = Path.of(System.getProperty("java.home"));
        String java = File.separatorChar == '\\' ? "java.exe" : "java";
        getExecOperations().exec(process -> {
            process.workingDir(project.toFile());
            process.environment("JAVA_HOME", javaHome.toString());
            process.commandLine(javaHome.resolve("bin").resolve(java), "-jar", launcher);
            process.args(arguments());
            configureProcess(process, project);
        });
    }

    protected abstract List<String> arguments();

    protected void configureProcess(ExecSpec process, Path project) {}

    public abstract static class Push extends YbCommandTask {
        public enum Type { SLOTH, FULL }

        private Type type = Type.SLOTH;
        private boolean verbose;
        private boolean adb;
        private boolean usb;
        private boolean launch = true;
        private boolean offline;

        @Option(option = "type", description = "Push type. Sloth is the default.")
        public void setType(Type type) { this.type = type; }

        @Option(option = "verbose", description = "Show nested Gradle build output and detailed command and network output.")
        public void setVerbose(boolean verbose) { this.verbose = verbose; }

        @Option(option = "adb", description = "Use ADB for the push instead of trying HTTP.")
        public void setAdb(boolean adb) { this.adb = adb; }

        @Option(option = "usb", description = "Push over a USB cable.")
        public void setUsb(boolean usb) { this.usb = usb; }

        @Option(option = "launch", description = "Launch the Robot Controller after a full push. Use --no-launch to skip.")
        public void setLaunch(boolean launch) { this.launch = launch; }

        void setOffline(boolean offline) { this.offline = offline; }

        @Override
        protected List<String> arguments() {
            List<String> args = new ArrayList<>(List.of("push", type.name().toLowerCase(Locale.ROOT)));
            if (verbose) args.add("--verbose");
            if (adb) args.add("--adb");
            if (usb) args.add("--usb");
            if (!launch) args.add("--no-launch");
            return args;
        }

        @Override
        protected void configureProcess(ExecSpec process, Path project) {
            // YB rebuilds and deploys through the wrapper while this Gradle build is still running.
            process.environment("YB_GRADLE_PROJECT_CACHE_DIR", project.resolve(".gradle/myrelib/push-build").toString());
            if (offline) process.environment("YB_GRADLE_OFFLINE", "1");
        }
    }

    public abstract static class Log extends YbCommandTask {
        private boolean crash;
        private boolean dump;
        private boolean usb;

        @Option(option = "crash", description = "Print Android's crash buffer and exit.")
        public void setCrash(boolean crash) { this.crash = crash; }

        @Option(option = "dump", description = "Print buffered logs and exit.")
        public void setDump(boolean dump) { this.dump = dump; }

        @Option(option = "usb", description = "Read logs over a USB cable.")
        public void setUsb(boolean usb) { this.usb = usb; }

        @Override
        protected List<String> arguments() {
            List<String> args = new ArrayList<>(List.of("log"));
            if (crash) args.add("--crash");
            if (dump) args.add("--dump");
            if (usb) args.add("--usb");
            return args;
        }
    }

    public abstract static class Config extends YbCommandTask {
        private String ssid;
        private String password;

        public Config() {
            notCompatibleWithConfigurationCache("YB can receive a Wi-Fi password as a task option.");
        }

        @Option(option = "ssid", description = "Set the Control Hub Wi-Fi SSID.")
        public void setSsid(String ssid) { this.ssid = ssid; }

        @Option(option = "password", description = "Set the Control Hub Wi-Fi password.")
        public void setPassword(String password) { this.password = password; }

        @Override
        protected List<String> arguments() {
            return ssid == null ? List.of("config") : List.of("config", "--ssid=" + ssid);
        }

        @Override
        protected void configureProcess(ExecSpec process, Path project) {
            if (password != null) process.environment("YB_CONFIG_PASSWORD", password);
        }
    }
}
