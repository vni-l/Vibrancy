package android.content;

import java.util.*;

public interface SharedPreferences {
    Map<String,String> getAll();
    boolean contains(String key);
    String getString(String key, String fallback);
    Editor edit();
    interface Editor {
        Editor putString(String key, String value);
        Editor remove(String key);
        boolean commit();
        void apply();
    }

    class Memory implements SharedPreferences, Editor {
        final Map<String,String> data = new HashMap<>();
        public Map<String,String> getAll() { return Map.copyOf(data); }
        public boolean contains(String key) { return data.containsKey(key); }
        public String getString(String key, String fallback) { return data.getOrDefault(key, fallback); }
        public Editor edit() { return this; }
        public Editor putString(String key, String value) {
            if (value == null) data.remove(key); else data.put(key,value);
            return this;
        }
        public Editor remove(String key) { data.remove(key); return this; }
        public boolean commit() { return true; }
        public void apply() {}
    }
}
