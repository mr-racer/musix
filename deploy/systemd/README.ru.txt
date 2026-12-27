Автозапуск MusiX после подключения диска

Причина сбоя 23 ноября 2026 года: /mnt/data указан в fstab с nofail.
Docker начал запуск контейнеров до монтирования этого диска, а пользовательская
musix-prod.service завершилась с 203/EXEC, не найдя autostart.sh. Раньше порядок
случайно был обратным: 13 ноября диск появился раньше Docker.

docker-data.conf добавляет RequiresMountsFor=/mnt/data к docker.service.
musix-prod.service проверяет диск и Docker перед запуском существующего
autostart.sh и повторяет неудачную попытку через 15 секунд. Пользовательская
служба не может использовать After=mnt-data.mount из системного менеджера.

Применение на хосте:

    sudo bash /mnt/data/v2-branch/deploy/systemd/repair-boot.sh --apply

Скрипт проверяет UUID диска и существующие данные PostgreSQL/Qdrant, сохраняет
прежние unit-файлы в /mnt/data/musix-snapshots/musix-boot-repair-XXXXXXXX,
устанавливает настройки и включает пользовательскую службу. Сам Docker
не перезапускается: новые зависимости действуют при следующем запуске демона.

Для немедленного восстановления останавливаются и запускаются существующие
контейнеры production-проекта musix-v2. Это обновляет bind mounts, сохраняя
развёрнутые образы и параметры контейнеров. Миграции, сборка, загрузка образов
и удаление данных не выполняются. Старый staging-туннель не затрагивается.
Намеренно остановленные дополнительные сервисы остаются остановленными.

Проверки после запуска:

    curl -fsS http://127.0.0.1:8000/api/v2/ready
    curl -fsS https://musixai.ru/api/v2/ready
    systemctl show docker -p RequiresMountsFor -p After
    systemctl --user show musix-prod -p UnitFileState -p Restart -p RestartUSec

Пользовательскую systemctl-команду выполнять от ivan. После восстановления
служба включена на следующий запуск пользовательского менеджера; текущие
контейнеры запускаются скриптом напрямую. При ошибке скрипт возвращает ненулевой
код: проверить названный контейнер через docker logs, не пересоздавать данные.

Для отката настроек восстановить прежний пользовательский unit из резервной
копии и прежний Docker drop-in, если он существовал; иначе удалить только
/etc/systemd/system/docker.service.d/musix-data.conf. Затем выполнить
sudo systemctl daemon-reload и systemctl --user daemon-reload от ivan.
