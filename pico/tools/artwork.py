"""Shared print textures for the studio, corridors and elevator."""
from pathlib import Path

ASPECT = {'lake': 2.0, 'grove': 1.5}


def print_uv(u, v, aspect, name):
    """Centre-crop to the mat. glTF's texture origin is the top left."""
    ratio = aspect / ASPECT[name]
    return .5 + (u - .5) * min(1, ratio), .5 - (v - .5) * min(1, 1 / ratio)


def bind_print(doc, data, material, name):
    """Embed a JPEG once per print material, including its mipmap sampler."""
    image = (Path(__file__).parent / 'prints' / (name + '.jpg')).read_bytes()
    data.extend(bytes(-len(data) % 4))
    views = doc['bufferViews']
    views.append(dict(buffer=0, byteOffset=len(data), byteLength=len(image)))
    data.extend(image)
    data.extend(bytes(-len(data) % 4))
    images = doc.setdefault('images', [])
    images.append(dict(name=name, bufferView=len(views)-1, mimeType='image/jpeg'))
    # Clamp at the paper edge to prevent the opposite side bleeding into it.
    doc.setdefault('samplers', [dict(magFilter=9729, minFilter=9987, wrapS=33071, wrapT=33071)])
    textures = doc.setdefault('textures', [])
    textures.append(dict(source=len(images)-1, sampler=0))
    material['pbrMetallicRoughness']['baseColorTexture'] = dict(index=len(textures)-1)
