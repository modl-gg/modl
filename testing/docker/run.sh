#!/bin/sh
set -eu
CONSOLE_FIFO=/tmp/modl-console
rm -f "$CONSOLE_FIFO"
mkfifo "$CONSOLE_FIFO"
cd /data
export HOME=/tmp
if [ -n "${SERVER_ARGUMENT_FILE:-}" ]; then
  exec java ${JVM_OPTS:-} "@$SERVER_ARGUMENT_FILE" ${SERVER_ARGS:-} 0<>"$CONSOLE_FIFO"
fi
: "${SERVER_JAR:?SERVER_JAR or SERVER_ARGUMENT_FILE is required}"
exec java ${JVM_OPTS:-} -jar "$SERVER_JAR" ${SERVER_ARGS:-} 0<>"$CONSOLE_FIFO"
