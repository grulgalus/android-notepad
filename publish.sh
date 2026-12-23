#!/usr/bin/env bash
# Vytvoří privátní GitHub repo a nahraje projekt: bash publish.sh [nazev-repa]
set -e
cd "$(dirname "$0")"
command -v git >/dev/null || pkg install -y git
command -v gh >/dev/null || pkg install -y gh
gh auth status >/dev/null 2>&1 || gh auth login
sed -i '/aapt2FromMavenOverride/d' gradle.properties
[ -d .git ] || git init -b main
git config user.name >/dev/null || git config user.name "$(gh api user -q .login)"
git config user.email >/dev/null || git config user.email "$(gh api user -q '"\(.id)+\(.login)@users.noreply.github.com"')"
git add .
git commit -m "Poznámkový blok" || true
gh repo create "${1:-poznamkovy-blok}" --private --source=. --push
