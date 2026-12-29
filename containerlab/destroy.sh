#!/usr/bin/env bash
set -euo pipefail

topology="${1:?Pass the workspace topology file path}"
lab_dir="$HOME/mpls-air-gapped-copilot/containerlab"
mkdir -p "$lab_dir"
cp "$topology" "$lab_dir/mpls-lab.clab.yml"
cp "$(dirname "$topology")/srl-common.cli" "$lab_dir/srl-common.cli"
cd "$lab_dir"
exec containerlab destroy -t mpls-lab.clab.yml
