#!/usr/bin/env python3
"""Shrink the voice model: store big float32 weights as float16 and cast back to float32 on load.
Only the storage changes; the maths still runs in float32. Usage: shrink_voice.py in.onnx out.onnx"""
import sys
import numpy as np
import onnx
from onnx import helper, numpy_helper

m = onnx.load(sys.argv[1])
g = m.graph
keep, casts = [], []
for t in g.initializer:
    a = numpy_helper.to_array(t) if t.data_type == onnx.TensorProto.FLOAT else None
    if a is None or a.size < 1024:
        keep.append(t)
        continue
    keep.append(numpy_helper.from_array(a.astype(np.float16), t.name + "_h"))
    casts.append(helper.make_node("Cast", [t.name + "_h"], [t.name], to=onnx.TensorProto.FLOAT))
del g.initializer[:]
g.initializer.extend(keep)
nodes = list(g.node)
del g.node[:]
g.node.extend(casts + nodes)
onnx.checker.check_model(m)
onnx.save(m, sys.argv[2])
