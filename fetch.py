#!/usr/bin/env python3
"""Fetch and check Mojang 26.4 and the Fabric Loader 0.20.1 server profile."""
import hashlib
import subprocess
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parent / 'build'
(root / 'compile').mkdir(parents=True, exist_ok=True)


def get(name, url, digest):
    path = root / name
    if not path.exists() or hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        partial = path.with_suffix('.part')
        subprocess.run(['curl', '-fsSL', '--retry', '2', url, '-o', str(partial)], check=True)
        if hashlib.sha256(partial.read_bytes()).hexdigest() != digest:
            raise ValueError(f'Invalid hash: {path}')
        partial.replace(path)
    return path


mc = get('server.jar',
         'https://piston-data.mojang.com/v1/objects/61082a6d523bb729ae1e775a0c3c74bdee576c27/server.jar',
         '1b7108022d738aa558ae4834cc361f9fc0082f63b9d4962f21b191866e62465d')
with zipfile.ZipFile(mc) as z:
    for kind in ('libraries', 'versions'):
        for line in z.read(f'META-INF/{kind}.list').decode().splitlines():
            digest, _, path = line.split('\t')
            data = z.read(f'META-INF/{kind}/{path}')
            if hashlib.sha256(data).hexdigest() != digest:
                raise ValueError(path)
            jar = root / Path(path).name
            if not jar.is_file() or hashlib.sha256(jar.read_bytes()).hexdigest() != digest:
                jar.write_bytes(data)

get('asm-9.10.1.jar', 'https://maven.fabricmc.net/org/ow2/asm/asm/9.10.1/asm-9.10.1.jar', 'ed825d10ab1399c8c0cb669e688cf0c8c82629b4c8399b58352b68e92ca10fcb')
get('asm-analysis-9.10.1.jar', 'https://maven.fabricmc.net/org/ow2/asm/asm-analysis/9.10.1/asm-analysis-9.10.1.jar', 'dede75a21306b65974ecd8f87114ff6970f09fb794157a4ca09ab25c888c2bfc')
get('asm-commons-9.10.1.jar', 'https://maven.fabricmc.net/org/ow2/asm/asm-commons/9.10.1/asm-commons-9.10.1.jar', '6d0abefb7cbf972ea16edb37ec14835372505063a45f976ab7ea889ed9497895')
get('asm-tree-9.10.1.jar', 'https://maven.fabricmc.net/org/ow2/asm/asm-tree/9.10.1/asm-tree-9.10.1.jar', '3dfb0d5b6a106cd40b5b250e39935fbf2f927f4477546a5369a3ac609cf0506b')
get('asm-util-9.10.1.jar', 'https://maven.fabricmc.net/org/ow2/asm/asm-util/9.10.1/asm-util-9.10.1.jar', '1bb99d091fba2597dc6d51193e9bbcf0d8447e7ed96bd8f0198b18152f09655c')
get('sponge-mixin-0.17.5+mixin.0.8.7.jar', 'https://maven.fabricmc.net/net/fabricmc/sponge-mixin/0.17.5+mixin.0.8.7/sponge-mixin-0.17.5+mixin.0.8.7.jar', '03f0065023bfc3045d71bfb99872451d9ad5a0800a5a0dac34ab8c7d5c134f5d')
get('fabric-loader-0.20.1.jar', 'https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar', 'd0c5a082e07410aaff9de7ab196aa6b4236002870f9ba3ad5c1260fcce5110ad')

# Loader supplies MixinExtras at runtime. Use that same nested jar to compile.
with zipfile.ZipFile(root / 'fabric-loader-0.20.1.jar') as z:
    (root / 'compile/mixinextras.jar').write_bytes(z.read('META-INF/jars/mixinextras-fabric-0.5.5.jar'))
