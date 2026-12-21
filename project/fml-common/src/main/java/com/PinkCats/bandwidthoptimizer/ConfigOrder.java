package com.PinkCats.bandwidthoptimizer;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;

final class ConfigOrder {
    private ConfigOrder() {}

    static boolean restore(CommentedConfig config, UnmodifiableConfig spec) {
        boolean changed = false;
        for (var entry : spec.entrySet()) {
            if (entry.getValue() instanceof UnmodifiableConfig section
                    && config.getRaw(entry.getKey()) instanceof CommentedConfig values) {
                changed |= restore(values, section);
            }
        }
        var expected = spec.entrySet().stream().map(UnmodifiableConfig.Entry::getKey).toList();
        var actual = config.entrySet().stream().map(UnmodifiableConfig.Entry::getKey).toList();
        if (actual.equals(expected) || actual.size() != expected.size() || !actual.containsAll(expected)) {
            return changed;
        }
        for (String key : expected) {
            String comment = config.getComment(key);
            Object value = config.remove(key);
            config.set(key, value);
            if (comment != null) {
                config.setComment(key, comment);
            }
        }
        return true;
    }
}
