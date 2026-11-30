#!/usr/bin/env bash
# Fingerprint native libs so two APKs (original vs ours) can be diffed as text.
# usage: lib_fingerprint.sh <dir with arm64-v8a .so files>
d="$1"
for f in "$d"/*.so; do
  b=$(basename "$f")
  echo "LIB $b size=$(stat -c %s "$f") needed=$(readelf -d "$f" 2>/dev/null | sed -n 's/.*NEEDED.*\[\(.*\)\]/\1/p' | sort | tr '\n' ',')"
done
v="$d/libggml-vulkan.so"
if [ -f "$v" ]; then
  s=$(strings -n 5 "$v")
  for k in bf16 q8_1 integer_dot coopmat _cm1 _cm2 f16acc flash_attn mul_mat_vec matmul; do echo "VK count[$k]=$(echo "$s" | grep -c "$k")"; done
  echo "$s" | grep -oE "^VK_(KHR|EXT|NV)_[a-z_0-9]+$" | sort -u | sed 's/^/VKEXT /'
  echo "$s" | grep -oE "^GGML_VK_[A-Z_0-9]+$" | sort -u | sed 's/^/VKENV /'
  echo "$s" | grep -E "^[a-z][a-z0-9_]{5,}$" | awk -F_ '{print $1"_"$2}' | sort | uniq -c | sort -k2 | sed 's/^ *//; s/^/VKFAM /'
fi
echo "GGMLVER $(strings -n 5 "$d/libggml-base.so" | grep -E '^0\.[0-9]+\.[0-9]+$' | head -1)"
