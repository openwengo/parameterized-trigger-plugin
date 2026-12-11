package hudson.plugins.parameterizedtrigger;

import hudson.EnvVars;
import hudson.model.AbstractBuild;
import hudson.model.InvisibleAction;
import hudson.model.Run;
import hudson.util.Secret;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import jenkins.model.RunAction2;
import jenkins.util.SystemProperties;

/**
 * @author <a href="mailto:nicolas.deloof@gmail.com">Nicolas De Loof</a>
 */
public class CapturedEnvironmentAction extends InvisibleAction implements RunAction2 {

    static final String RETAINED_VARIABLES = CapturedEnvironmentAction.class.getName() + ".retainedVariables";

    private transient volatile EnvVars env;
    private String encryptedContext;

    public CapturedEnvironmentAction(EnvVars env) {
        this.env = env;
    }

    public EnvVars getCapturedEnvironment() {
        EnvVars current = env;
        if (current != null) {
            return current;
        }
        EnvVars restored = new EnvVars();
        if (encryptedContext != null) {
            Secret context = Secret.decrypt(encryptedContext);
            if (context == null) {
                throw new IllegalStateException("Cannot decrypt retained trigger variables");
            }
            Properties values = new Properties();
            try {
                values.load(new StringReader(context.getPlainText()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            for (String name : values.stringPropertyNames()) {
                restored.put(name, values.getProperty(name));
            }
        }
        env = restored;
        return restored;
    }

    @Override
    public void onAttached(final Run<?, ?> r) {
        String configured = SystemProperties.getString(RETAINED_VARIABLES, "");
        EnvVars live = env;
        if (configured.isBlank()
                || live == null
                || encryptedContext != null
                || !(r instanceof AbstractBuild<?, ?> build)) {
            return;
        }
        Set<String> sensitive = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        sensitive.addAll(build.getSensitiveBuildVariables());
        Properties values = new Properties();
        for (String entry : configured.split(",")) {
            String name = entry.trim();
            String value = live.get(name);
            if (!name.isEmpty() && value != null && !sensitive.contains(name)) {
                values.setProperty(name, value);
            }
        }
        if (!values.isEmpty()) {
            StringWriter buffer = new StringWriter();
            try {
                values.store(buffer, null);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            encryptedContext = Secret.fromString(buffer.toString()).getEncryptedValue();
        }
    }

    @Override
    public void onLoad(final Run<?, ?> r) {
        // Decrypt on first use, so a build remains viewable even if its controller key is unavailable.
        env = null;
    }
}
