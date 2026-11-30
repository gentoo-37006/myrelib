package gentoo.myrelib.yb;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;

import java.io.IOException;

public class YbPlugin implements Plugin<Project> {
    @Override
    public void apply(Project project) {
        if (project != project.getRootProject()) {
            throw new GradleException("Apply the myrelib YB plugin to the root project.");
        }
        Directory directory = project.getLayout().getProjectDirectory();
        boolean offline = project.getGradle().getStartParameter().isOffline();
        project.getTasks().register("ybPush", YbCommandTask.Push.class, task -> {
            configureCommand(task, directory, "Push Sloth code or install the Robot Controller APK.");
            task.setOffline(offline);
        });
        project.getTasks().register("ybLog", YbCommandTask.Log.class, task ->
                configureCommand(task, directory, "Read Robot Controller logs."));
        project.getTasks().register("ybConfig", YbCommandTask.Config.class, task ->
                configureCommand(task, directory, "Set or view YB's Control Hub Wi-Fi settings."));
        project.getTasks().register("genYbRuns", GenerateYbRunConfigurations.class, task -> {
            task.setGroup("yb");
            task.setDescription("Create local Android Studio configurations for Sloth Push and Full Push.");
            task.getProjectDirectory().set(directory);
        });

        // Gradle sync configures the project without executing its tasks.
        try {
            GenerateYbRunConfigurations.generate(directory.getAsFile().toPath());
        } catch (IOException error) {
            project.getLogger().warn("Could not generate the YB run configurations: {}", error.getMessage());
        }
    }

    private void configureCommand(YbCommandTask task, Directory directory, String description) {
        task.setGroup("yb");
        task.setDescription(description);
        task.getProjectDirectory().set(directory);
    }
}
