#!/usr/bin/env bash
# Install the boot ordering fix and reopen existing production bind mounts.
# Run on the host: sudo bash /mnt/data/v2-branch/deploy/systemd/repair-boot.sh --apply
set -Eeuo pipefail

fail() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
[[ ${1:-} == --apply && $# == 1 ]] || fail 'Usage: sudo bash repair-boot.sh --apply'
[[ $EUID == 0 ]] || fail 'Run on the host with sudo; systemd and Docker access are required.'

source_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)
prod_dir=/mnt/data/musix-v2-prod
deploy_dir=/mnt/data/v2-branch/deploy
operator=ivan
operator_uid=$(id -u "$operator")
operator_group=$(id -gn "$operator")
user_unit=/home/ivan/.config/systemd/user/musix-prod.service
docker_dropin=/etc/systemd/system/docker.service.d/musix-data.conf
userctl() {
    runuser -u "$operator" -- env XDG_RUNTIME_DIR="/run/user/$operator_uid" \
        DBUS_SESSION_BUS_ADDRESS="unix:path=/run/user/$operator_uid/bus" systemctl --user "$@"
}

# Refuse recovery on the empty directory beneath the real production disk.
mountpoint --quiet /mnt/data || fail '/mnt/data is not mounted.'
disk_uuid=$(findmnt -rn -o UUID --mountpoint /mnt/data | sort -u)
[[ $disk_uuid == 1ba78e91-9cb7-46eb-b979-8742c7da8934 ]] || fail 'Unexpected production filesystem.'
[[ -s $prod_dir/pg/18/docker/PG_VERSION ]] || fail 'Existing PostgreSQL data was not found.'
[[ $(cat "$prod_dir/pg/18/docker/PG_VERSION") == 18 ]] || fail 'Unexpected PostgreSQL version.'
[[ -d $prod_dir/qdrant/collections/tracks ]] || fail 'Existing Qdrant collection was not found.'
for path in "$deploy_dir/nginx/media.prod.conf" "$deploy_dir/nginx/nginx.conf" \
    "$deploy_dir/nginx/v2-prod.conf" "$deploy_dir/searxng/settings.yml" \
    "$source_dir/docker-data.conf" "$source_dir/musix-prod.service"; do
    [[ -s $path && -f $path ]] || fail "Missing regular file: $path"
done
[[ -x $prod_dir/autostart.sh ]] || fail 'Existing autostart script was not found.'
[[ -S /run/user/$operator_uid/bus ]] || fail 'The operator user manager is not running.'
docker info --format '{{.ServerVersion}}' >/dev/null
userctl show-environment >/dev/null

# Inspect the deployed containers, not a new Compose configuration or image tag.
container_rows=$(docker ps --all --filter label=com.docker.compose.project=musix-v2 \
    --format '{{.ID}} {{.Label "com.docker.compose.service"}}')
declare -A containers=()
declare -A selected=()
services=(postgres qdrant searxng api nginx worker worker-media worker-ai worker-assistant ml ml-sound ml-clap)
while read -r container_id service; do
    [[ -n $container_id && -n $service ]] || continue
    case " ${services[*]} " in *" $service "*) ;; *) continue ;; esac
    [[ -z ${containers[$service]:-} ]] || fail "Multiple containers for service: $service"
    containers[$service]=$container_id
done <<< "$container_rows"
for service in postgres qdrant searxng api nginx; do
    [[ -n ${containers[$service]:-} ]] || fail "Existing container missing: $service"
    selected[$service]=${containers[$service]}
done
for service in worker worker-media worker-ai worker-assistant ml ml-sound ml-clap; do
    container_id=${containers[$service]:-}
    [[ -n $container_id ]] || continue
    state=$(docker inspect --format '{{.State.Status}}' "$container_id")
    start_error=$(docker inspect --format '{{.State.Error}}' "$container_id")
    # Keep intentionally stopped optional services stopped. Retry boot failures.
    if [[ $state == running || $state == restarting || -n $start_error ]]; then
        selected[$service]=$container_id
    fi
done

backup_dir=$(mktemp -d /mnt/data/musix-snapshots/musix-boot-repair-XXXXXXXX)
chmod 700 "$backup_dir"
[[ ! -f $user_unit ]] || cp -a -- "$user_unit" "$backup_dir/musix-prod.service.before"
[[ ! -f $docker_dropin ]] || cp -a -- "$docker_dropin" "$backup_dir/docker-data.conf.before"
docker inspect --format '{{.Name}} status={{.State.Status}} started={{.State.StartedAt}} error={{.State.Error}}' \
    "${selected[@]}" > "$backup_dir/container-state.before.txt"
printf 'Backup: %s\n' "$backup_dir"

# No Docker daemon restart: unrelated applications stay running.
install -D -m 0644 -o root -g root "$source_dir/docker-data.conf" "$docker_dropin"
install -D -m 0644 -o "$operator" -g "$operator_group" "$source_dir/musix-prod.service" "$user_unit"
systemctl daemon-reload
userctl daemon-reload
userctl stop musix-prod.service
userctl enable musix-prod.service
userctl reset-failed musix-prod.service

# A container started before /mnt/data was mounted may still hold a bind mount
# into the underlying root filesystem. Stop/start refreshes that mount while
# preserving the exact deployed image, environment and container configuration.
docker stop --timeout 120 "${selected[@]}"
wait_healthy() {
    local service=$1 container_id=${selected[$1]} status deadline=$((SECONDS + 180))
    while (( SECONDS < deadline )); do
        status=$(docker inspect --format '{{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{end}}' "$container_id")
        [[ $status != 'running healthy' ]] || return 0
        case $status in exited*|dead*) fail "$service stopped during recovery." ;; esac
        sleep 2
    done
    fail "$service did not become healthy within 180 seconds; inspect its Docker logs."
}
docker start "${selected[postgres]}" "${selected[qdrant]}" "${selected[searxng]}"
wait_healthy postgres
wait_healthy qdrant
host_pg_inode=$(stat -Lc '%d:%i' "$prod_dir/pg/18/docker/PG_VERSION")
container_pg_inode=$(docker exec "${selected[postgres]}" stat -Lc '%d:%i' /var/lib/postgresql/18/docker/PG_VERSION)
[[ $host_pg_inode == "$container_pg_inode" ]] || fail 'PostgreSQL is not using the mounted production data.'

docker start "${selected[api]}"
wait_healthy api
docker start "${selected[nginx]}"
curl --noproxy '*' --fail --silent --show-error --retry 10 --retry-connrefused --retry-delay 2 \
    --connect-timeout 3 --max-time 10 http://127.0.0.1:8000/api/v2/ready
printf '\n'

optional_failed=0
for service in ml ml-sound ml-clap worker worker-media worker-ai worker-assistant; do
    [[ -n ${selected[$service]:-} ]] || continue
    if ! docker start "${selected[$service]}"; then
        printf 'Could not start optional service: %s\n' "$service" >&2
        optional_failed=1
    fi
done

docker ps --all --filter label=com.docker.compose.project=musix-v2 \
    --format 'table {{.Names}}\t{{.Status}}\t{{.Ports}}'
printf '\nDocker mount dependency:\n'
systemctl show docker.service -p RequiresMountsFor -p After
printf '\nMusiX retry policy:\n'
userctl show musix-prod.service -p UnitFileState -p Restart -p RestartUSec
printf '\nPublic readiness:\n'
curl --noproxy '*' --fail --silent --show-error --retry 3 --retry-delay 2 \
    --connect-timeout 8 --max-time 15 https://musixai.ru/api/v2/ready
printf '\n'
(( optional_failed == 0 )) || fail 'The website recovered, but an optional service still needs attention.'
printf 'MusiX recovered. Boot ordering and retry policy installed.\n'
