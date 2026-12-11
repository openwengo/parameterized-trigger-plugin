package hudson.plugins.parameterizedtrigger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import hudson.EnvVars;
import hudson.model.FreeStyleBuild;
import hudson.model.ParametersAction;
import hudson.model.TaskListener;
import hudson.util.XStream2;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class RetainedTriggerVariablesTest {
    @Test
    void restoresOnlySelectedNonSensitiveValuesFromBuildXml() throws Exception {
        FreeStyleBuild run = mock(FreeStyleBuild.class);
        when(run.getSensitiveBuildVariables()).thenReturn(Set.of("PASSWORD"));
        String metadata = "value=42\nsecond line\\π";
        EnvVars env = new EnvVars("VERSION_FROM_TOOL", metadata, "PASSWORD", "private-test-value");
        env.put("UNSELECTED", "omitted-test-value");
        env.put("EMPTY_VALUE", "");
        CapturedEnvironmentAction action = new CapturedEnvironmentAction(env);
        XStream2 xstream = new XStream2();
        String setting = CapturedEnvironmentAction.RETAINED_VARIABLES;
        String before = System.getProperty(setting);
        try {
            System.clearProperty(setting);
            action.onAttached(run);
            String oldXml = xstream.toXML(action);
            assertFalse(oldXml.contains("encryptedContext"));
            CapturedEnvironmentAction old = (CapturedEnvironmentAction) xstream.fromXML(oldXml);
            old.onLoad(run);
            assertTrue(old.getCapturedEnvironment().isEmpty());

            System.setProperty(setting, "VERSION_FROM_TOOL, EMPTY_VALUE, password, NEVER_DEFINED");
            action.onAttached(run);
            assertEquals(env, action.getCapturedEnvironment());
            String xml = xstream.toXML(action);
            assertTrue(xml.contains("encryptedContext"));
            assertFalse(xml.contains("value=42"));
            assertFalse(xml.contains("private-test-value"));
            assertFalse(xml.contains("omitted-test-value"));

            CapturedEnvironmentAction restored = (CapturedEnvironmentAction) xstream.fromXML(xml);
            restored.onLoad(run);
            assertEquals(
                    new EnvVars("VERSION_FROM_TOOL", metadata, "EMPTY_VALUE", ""), restored.getCapturedEnvironment());
            when(run.getAction(CapturedEnvironmentAction.class)).thenReturn(restored);
            PredefinedBuildParameters config = new PredefinedBuildParameters("VERSION=${VERSION_FROM_TOOL}");
            ParametersAction pending = (ParametersAction) config.getAction(run, TaskListener.NULL);
            assertEquals(metadata, pending.getParameter("VERSION").getValue());
        } finally {
            if (before == null) {
                System.clearProperty(setting);
            } else {
                System.setProperty(setting, before);
            }
        }
    }
}
