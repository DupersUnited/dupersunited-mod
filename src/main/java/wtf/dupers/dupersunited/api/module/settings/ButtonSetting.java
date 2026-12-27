package wtf.dupers.dupersunited.api.module.settings;

import com.google.gson.JsonElement;

import java.util.function.Supplier;

public class ButtonSetting extends Setting<String> {

    private final Runnable action;
    private final Supplier<String> label;

    public ButtonSetting(String name, Runnable action) {
        super(name, name);
        this.action = action;
        this.label = () -> name;
    }

    public ButtonSetting(String name, Supplier<String> label, Runnable action) {
        super(name, name);
        this.action = action;
        this.label = label;
    }

    @Override
    public String getName() {
        return label.get();
    }

    @Override
    public boolean setValue(String value) {
        return false;
    }

    public void press() {
        action.run();
    }

    @Override
    public boolean shouldSaveConfig() {
        return false;
    }

    @Override
    public JsonElement writeJson() {
        throw new UnsupportedOperationException();
    }

    @Override
    public void readJson(JsonElement element) {
        throw new UnsupportedOperationException();
    }
}