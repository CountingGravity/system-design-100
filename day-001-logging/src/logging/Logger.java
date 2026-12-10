package logging;

import java.time.Instant;

public class Logger {
    private final String name;
    private final Level level;
    private final Sink sink;

    public Logger(String name, Level level, Sink sink) {
        this.name = name;
        this.level = level;
        this.sink = sink;
    }

    public void trace(String msg) {
        log(Level.TRACE, msg);
    }
    public void debug(String msg) {
        log(Level.DEBUG, msg);
    }

    public void info(String msg) {
        log(Level.INFO, msg);
    }

    public void warn(String msg) {
        log(Level.WARN, msg);
    }
    public void error(String msg) {
        log(Level.ERROR, msg);
    }

    private void log(Level msgLevel, String msg) {
        if(isEnabled(msgLevel)){
            String line = Instant.now() + " " + msgLevel + " [" + this.name + "] " + msg;
            sink.write(line);
        }
    }
    public boolean isEnabled(Level level) { return level.compareTo(this.level) >= 0; }
}

