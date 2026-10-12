#!/bin/sh
set -e

echo "Preparing database schema..."
python bootstrap_db.py

echo "Starting application..."
exec "$@"
