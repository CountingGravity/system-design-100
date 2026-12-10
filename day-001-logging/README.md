# system-design-100
Functional

Five levels, TRACE < DEBUG < INFO < WARN < ERROR. A logger set to INFO drops DEBUG and TRACE.

Several outputs at once (called sinks): console, file and JSON.

Each sink has its own minimum level. For example, the console shows DEBUG while the file keeps only WARN and above.

Adding a new sink later, such as Kafka, must not require changing the logging.Logger class.

Non-functional

A disabled level costs almost nothing, because log.debug(...) sits inside hot loops.

Thread-safe: many threads log at once.

One broken sink (say the disk is full) must never crash the app or stop the other sinks.
