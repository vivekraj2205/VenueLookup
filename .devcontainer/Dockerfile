FROM mcr.microsoft.com/devcontainers/java:21-bookworm
USER root
RUN apt-get update && apt-get install -y --no-install-recommends postgresql postgresql-contrib nginx openssl curl python3 python3-venv ca-certificates && rm -rf /var/lib/apt/lists/*
USER vscode
