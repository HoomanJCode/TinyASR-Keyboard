package io.github.hoomanjcode.tinyasrkeyboard;

import java.util.function.BooleanSupplier;

/** Battery optimization is optional and never affects the four setup steps. */
final class SetupStatus {
    final int completed;
    final boolean enabled, selected, microphone, files;

    SetupStatus(boolean enabled, boolean selected, boolean microphone, boolean files) {
        this.enabled = enabled;
        this.selected = enabled && selected;
        this.microphone = microphone;
        this.files = files;
        completed = (enabled ? 1 : 0) + (this.selected ? 1 : 0) +
                (microphone ? 1 : 0) + (files ? 1 : 0);
    }

    boolean ready() { return completed == 4; }

    String guidance() {
        if (!enabled) return "Turn on TinyASR Keyboard in Android to get started.";
        if (!selected) return "Choose TinyASR as your active keyboard.";
        if (!microphone) return "Allow the microphone to type by voice.";
        if (!files) return "Choose your speech languages and download the missing files.";
        return "Try speaking in the field below. Your voice stays on this device.";
    }

    static boolean offerBatterySettings(int sdk, BooleanSupplier exempt) {
        if (sdk < 23) return false;
        try {
            return !exempt.getAsBoolean();
        } catch (RuntimeException unavailable) {
            // Do not suggest a change if the device cannot report its current policy.
            return false;
        }
    }
}
