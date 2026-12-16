package com.krovex.launcher.ui.deck;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.JComponent;

/**
 * Base for painted deck parts that are not buttons or panels: a plain JComponent has no accessible context (its
 * getAccessibleContext() is null), so screen readers would skip it and setAccessibleName would fail. Role: label.
 */
public class DeckComponent extends JComponent {
    @Override public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override public AccessibleRole getAccessibleRole() { return AccessibleRole.LABEL; }
            };
        }
        return accessibleContext;
    }
}
