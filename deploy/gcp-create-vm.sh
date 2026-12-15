#!/usr/bin/env bash
# GCP Cloud Shell 에서 한 번 실행: VM, 고정 IP, 방화벽(80·443)을 만든다.
# 사용: bash deploy/gcp-create-vm.sh
set -euo pipefail

PROJECT="${PROJECT:-$(gcloud config get-value project 2>/dev/null)}"
REGION=asia-northeast3          # 서울
ZONE=asia-northeast3-a
VM=meonjeobom
IP_NAME=meonjeobom-ip

[ -n "$PROJECT" ] || { echo "프로젝트가 없음: gcloud config set project <프로젝트ID>"; exit 1; }
echo "프로젝트: $PROJECT"
gcloud services enable compute.googleapis.com --project "$PROJECT"

# 고정 IP (앱에 박힐 주소라 바뀌면 안 됨)
gcloud compute addresses describe "$IP_NAME" --region "$REGION" --project "$PROJECT" >/dev/null 2>&1 \
  || gcloud compute addresses create "$IP_NAME" --region "$REGION" --project "$PROJECT"
IP=$(gcloud compute addresses describe "$IP_NAME" --region "$REGION" --project "$PROJECT" --format='value(address)')

# 방화벽: 웹(80, 443)만 연다. 8080은 열지 않는다 (Caddy가 앞에서 받음)
gcloud compute firewall-rules describe allow-web --project "$PROJECT" >/dev/null 2>&1 \
  || gcloud compute firewall-rules create allow-web --project "$PROJECT" \
       --allow tcp:80,tcp:443 --target-tags web --source-ranges 0.0.0.0/0

# VM: e2-small(2 vCPU 공유, 2GB) + Ubuntu 24.04
gcloud compute instances describe "$VM" --zone "$ZONE" --project "$PROJECT" >/dev/null 2>&1 \
  || gcloud compute instances create "$VM" --project "$PROJECT" --zone "$ZONE" \
       --machine-type e2-small --image-family ubuntu-2404-lts-amd64 --image-project ubuntu-os-cloud \
       --boot-disk-size 20GB --tags web --address "$IP"

DOMAIN="$(echo "$IP" | tr . -).sslip.io"
echo
echo "VM 준비 끝"
echo "  고정 IP : $IP"
echo "  주소    : https://$DOMAIN"
echo
echo "다음: gcloud compute ssh $VM --zone $ZONE  으로 접속해서 setup-vm.sh 실행"
