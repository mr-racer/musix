#!/bin/sh
# Stops worker-media and worker when /mnt/data (Postgres) or /srv/share/musix_data (uploads/imports)
# drops below its free-space floor.
DATA_MIN_KB=10485760    # 10 GiB on /mnt/data
SHARE_MIN_KB=31457280   # 30 GiB on /srv/share/musix_data

while true; do
  data_free=$(df --output=avail -k /mnt/data | tail -1 | tr -d ' ')
  if [ -n "$data_free" ] && [ "$data_free" -lt "$DATA_MIN_KB" ]; then
    docker stop musix-v2-worker-media-1 musix-v2-worker-1 >/dev/null 2>&1 && \
      echo "$(date -Is) stopped workers: /mnt/data ${data_free} KiB free"
  fi
  if [ -d /srv/share/musix_data ]; then
    share_free=$(df --output=avail -k /srv/share/musix_data | tail -1 | tr -d ' ')
    if [ -n "$share_free" ] && [ "$share_free" -lt "$SHARE_MIN_KB" ]; then
      docker stop musix-v2-worker-media-1 musix-v2-worker-1 >/dev/null 2>&1 && \
        echo "$(date -Is) stopped workers: /srv/share/musix_data ${share_free} KiB free"
    fi
  fi
  sleep 15
done
