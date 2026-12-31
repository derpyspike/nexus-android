#!/usr/bin/env python3
# Copyright (c) 2026 Jentastic contributors
# SPDX-License-Identifier: GPL-3.0-or-later
"""Makes the two ONNX models of the app's voice notes from FocalCodec at 25 Hz. See guide/voice.md.

    git clone https://github.com/lucadellalib/focalcodec
    pip install torch safetensors huggingface_hub numpy onnx onnxruntime
    python export_focalcodec.py focalcodec OUTPUT_DIR

The changes to the network are exact: the inverse FFT becomes a transposed convolution (ONNX has no complex type) and
the encoder's 268 MB position table, which only depends on the distance, is stored as one row. The weights then go to
64 levels (6 bits) in blocks of 32, except the encoder's convolutions, which need 8 bits per channel to keep their
quality. Each weight still takes a byte in the file, which the APK's own compression brings under 6 bits.
"""
import collections
import math
import os
import sys
import tempfile

import numpy as np
import onnx
import onnxruntime as ort
import torch
from onnx import helper, numpy_helper
from onnxruntime.quantization.matmul_nbits_quantizer import MatMulNBitsQuantizer

MODEL = "lucadellalib/focalcodec_25hz"


class RealIstftHead(torch.nn.Module):
    def __init__(self, head):
        super().__init__()
        n, self.hop = head.n_fft, head.hop_length
        bins = n // 2 + 1
        angle = 2 * math.pi * torch.arange(bins).double()[:, None] * torch.arange(n).double()[None] / n
        weight = torch.full((bins, 1), 2.0).double()
        weight[0] = weight[-1] = 1
        window = torch.hann_window(n).double()
        basis = torch.cat([torch.cos(angle) * weight / n, -torch.sin(angle) * weight / n]) * window
        self.proj, self.pad = head.proj, (n - self.hop) // 2
        self.register_buffer("basis", basis.float()[:, None])
        self.register_buffer("envelope", (window**2).float()[None, None])

    def forward(self, x):
        mag, phase = self.proj(x).chunk(2, -1)
        mag = mag.exp().clamp(max=1e2)
        z = torch.cat([mag * phase.cos(), mag * phase.sin()], -1).permute(0, 2, 1)
        overlap = torch.nn.functional.conv_transpose1d
        signal = overlap(z, self.basis, stride=self.hop) / overlap(
            torch.ones_like(z[:, :1]), self.envelope, stride=self.hop
        )
        return signal[:, 0, self.pad : -self.pad]


class Call(torch.nn.Module):
    def __init__(self, model, method):
        super().__init__()
        self.model, self.method = model, method

    def forward(self, x):
        return getattr(self.model, self.method)(x)


def shrink_position_table(graph):
    table = next(i for i in graph.initializer if list(i.dims) == [16, 2048, 2048])
    values = numpy_helper.to_array(table)
    rows = np.concatenate([values[:, :0:-1, 0], values[:, 0, :]], 1)
    first = next(n for n in graph.node if table.name in n.input)
    second = next(n for n in graph.node if first.output[0] in n.input)
    length = next(n for n in graph.node if first.input[2] in n.output).input[0]
    graph.initializer.remove(table)
    graph.initializer.append(numpy_helper.from_array(rows.copy(), "rp_rows"))
    for name, value in (("rp_0", 0), ("rp_1", 1), ("rp_axis0", [0]), ("rp_axis1", [1]), ("rp_zero", 2047)):
        graph.initializer.append(numpy_helper.from_array(np.array(value, dtype=np.int64), name))
    nodes = [
        helper.make_node("Range", ["rp_0", length, "rp_1"], ["rp_range"]),
        helper.make_node("Unsqueeze", ["rp_range", "rp_axis1"], ["rp_i"]),
        helper.make_node("Unsqueeze", ["rp_range", "rp_axis0"], ["rp_j"]),
        helper.make_node("Sub", ["rp_j", "rp_i"], ["rp_distance"]),
        helper.make_node("Add", ["rp_distance", "rp_zero"], ["rp_index"]),
        helper.make_node("Gather", ["rp_rows", "rp_index"], [second.output[0]], axis=1),
    ]
    at = list(graph.node).index(first)
    graph.node.remove(first)
    graph.node.remove(second)
    for node in reversed(nodes):
        graph.node.insert(at, node)


def quantize_convolutions(graph):
    weights = {i.name: i for i in graph.initializer}
    uses = collections.Counter(i for n in graph.node for i in n.input)
    dequantize = {}
    for node in graph.node:
        if node.op_type not in ("Conv", "ConvTranspose") or node.input[1] not in weights:
            continue
        name = node.input[1]
        w = numpy_helper.to_array(weights[name])
        if w.size < 20000 or w.dtype != np.float32:
            continue
        if name not in dequantize:
            scale = np.maximum(np.abs(w).max(axis=tuple(range(1, w.ndim))) / 127, 1e-12).astype(np.float32)
            q = np.clip(np.round(w / scale.reshape((-1,) + (1,) * (w.ndim - 1))), -127, 127).astype(np.int8)
            for suffix, value in (("_q", q), ("_s", scale), ("_z", np.zeros(len(scale), np.int8))):
                graph.initializer.append(numpy_helper.from_array(value, name + suffix))
            inputs = [name + "_q", name + "_s", name + "_z"]
            dequantize[name] = helper.make_node("DequantizeLinear", inputs, [name + "_f"], axis=0)
        node.input[1] = name + "_f"
    for name, node in dequantize.items():
        if uses[name] == 1:
            graph.initializer.remove(weights[name])
        graph.node.insert(0, node)


def six_bits(graph, convolutions):
    weights = {i.name: i for i in graph.initializer}

    def put(name, value):
        weights[name].CopyFrom(numpy_helper.from_array(value, name))

    for node in graph.node:
        if node.op_type == "MatMulNBits":
            q = numpy_helper.to_array(weights[node.input[1]]).astype(np.int16) - 128
            scale = numpy_helper.to_array(weights[node.input[2]])
            put(node.input[1], (np.clip(np.round(q / 4), -32, 31) + 128).astype(np.uint8))
            put(node.input[2], (scale * 4).astype(scale.dtype))
        elif node.op_type == "DequantizeLinear" and convolutions:
            q = numpy_helper.to_array(weights[node.input[0]]).astype(np.float32)
            scale = numpy_helper.to_array(weights[node.input[1]])
            put(node.input[0], np.clip(np.round(q * 31 / 127), -31, 31).astype(np.int8))
            put(node.input[1], (scale * np.float32(127 / 31)).astype(scale.dtype))


def export(module, example, source, target, path):
    with tempfile.TemporaryDirectory() as tmp:
        full, basic = os.path.join(tmp, "full.onnx"), os.path.join(tmp, "basic.onnx")
        axes = {source: {0: "batch", 1: "time"}, target: {0: "batch", 1: "time"}}
        torch.onnx.export(
            module.eval(), (example,), full, input_names=[source], output_names=[target], dynamic_axes=axes,
            opset_version=17, dynamo=False,
        )
        options = ort.SessionOptions()
        options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_BASIC
        options.optimized_model_filepath = basic
        ort.InferenceSession(full, options, providers=["CPUExecutionProvider"])
        quantizer = MatMulNBitsQuantizer(onnx.load(basic), bits=8, block_size=32, is_symmetric=True, accuracy_level=4)
        quantizer.process()
        model = quantizer.model.model
        quantize_convolutions(model.graph)
        six_bits(model.graph, convolutions=target == "sig")
        if target == "toks":
            shrink_position_table(model.graph)
        used = {i for n in model.graph.node for i in n.input}
        for unused in [i for i in model.graph.initializer if i.name not in used]:
            model.graph.initializer.remove(unused)
        onnx.save(model, path)
    print(path, os.path.getsize(path) // 10**6, "MB")


@torch.no_grad()
def main(source, output):
    sys.path.insert(0, source)
    from focalcodec import FocalCodec

    os.makedirs(output, exist_ok=True)
    codec = FocalCodec.from_pretrained(MODEL).eval().requires_grad_(False)
    signal = 0.1 * torch.randn(1, 64640)
    codes = codec.sig_to_toks(signal)
    expected = codec.toks_to_sig(codes)
    codec.decoder.head = RealIstftHead(codec.decoder.head)
    assert (codec.toks_to_sig(codes) - expected).abs().max() < 1e-4
    export(Call(codec, "sig_to_toks"), signal, "sig", "toks", os.path.join(output, "focalcodec_25hz_encoder.onnx"))
    export(Call(codec, "toks_to_sig"), codes[:, :40], "toks", "sig", os.path.join(output, "focalcodec_25hz_decoder.onnx"))


if __name__ == "__main__":
    main(*sys.argv[1:3])
