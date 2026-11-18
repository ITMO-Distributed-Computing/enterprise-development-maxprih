FROM postgres:17

RUN export DEBIAN_FRONTEND=noninteractive \
    && echo 'APT::Install-Recommends "0";\nAPT::Install-Suggests "0";' > /etc/apt/apt.conf.d/01norecommend \
    && apt-get update -y \
    && apt-get install -y curl ca-certificates locales python3 python3-pip python3-psycopg2 \
    && localedef -i en_US -c -f UTF-8 -A /usr/share/locale/locale.alias en_US.UTF-8 \
    && pip3 install --break-system-packages 'patroni[kubernetes]==4.1.5' \
    && mkdir -p /home/postgres \
    && chown postgres:postgres /home/postgres \
    && sed -i 's|/var/lib/postgresql.*|/home/postgres:/bin/bash|' /etc/passwd \
    && chmod 775 /home/postgres \
    && apt-get remove -y python3-pip \
    && apt-get autoremove -y \
    && apt-get clean \
    && rm -rf /var/lib/apt/lists/* /root/.cache

COPY entrypoint.sh bootstrap.sh bootstrap.sql /home/postgres/
RUN chmod 755 /home/postgres/entrypoint.sh /home/postgres/bootstrap.sh \
    && chown postgres:postgres /home/postgres/entrypoint.sh /home/postgres/bootstrap.sh /home/postgres/bootstrap.sql

ENV LC_ALL=en_US.UTF-8 LANG=en_US.UTF-8
USER postgres
WORKDIR /home/postgres
CMD ["/home/postgres/entrypoint.sh"]
