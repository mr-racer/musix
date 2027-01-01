"""The GPU stages' models in less of the card, without changing what they compute: the card is
shared with llama-server, and what a stage peaks at decides whether the analysis runs at all.

- `cast_once`: the separators run in fp32 weights under fp16 autocast, which keeps an fp16 copy
  of every Linear and Conv weight next to the original. Casting those weights once gives the
  same bits without the two extra halves.
- `lean_songformer`: SongFormer reads the 10th hidden state of two 12-layer conformers whose
  attention writes out every time x time matrix. Here the attention is torch's own (the same
  formula, no matrices), the two unread layers are gone, and the spectrogram and convolutions in
  front run over the song in pieces with enough context that the seams do not exist."""

from __future__ import annotations

import contextlib
from collections.abc import Iterator
from typing import Any

READ_LAYER = 10  # modeling_songformer: hidden_states[10] of MuQ and of MusicFM
PIECE, CONTEXT = 1600, 32  # mel frames (100 a second); both divide by the convolutions' stride of 4


def cast_once(model: Any, dtype: Any) -> None:
    """Only the layers autocast itself casts; norms and bare parameters stay in fp32."""
    import torch

    kinds = (torch.nn.Linear, torch.nn.modules.conv._ConvNd)
    for m in model.modules():
        if isinstance(m, kinds):
            for p in m.parameters(recurse=False):
                p.data = p.data.to(dtype)


@contextlib.contextmanager
def roformer_loads_in_ram() -> Iterator[None]:
    """audio-separator reads a Roformer's checkpoint onto the card next to the model it fills:
    the dereverb model alone took 1.7 GB so. It moves the model there itself afterwards, so
    here it is filled, and its weights cast, in RAM."""
    import torch
    from audio_separator.separator.roformer.roformer_loader import RoformerLoader

    was = RoformerLoader.load_model

    def load_model(self: Any, model_path: str, config: Any, device: str = "cpu") -> Any:
        out = was(self, model_path=model_path, config=config, device="cpu")
        if out.success and out.model is not None:
            cast_once(out.model, torch.float16)
        return out

    RoformerLoader.load_model = load_model
    try:
        yield
    finally:
        RoformerLoader.load_model = was


def _attention(self: Any, hidden_states: Any, relative_position_embeddings: Any = None, **_: Any) -> tuple[Any, None]:
    """Wav2Vec2ConformerSelfAttention.forward for rotary positions and no mask."""
    from torch.nn.functional import scaled_dot_product_attention

    b, _t, _ = hidden_states.shape
    rotated = self._apply_rotary_embedding(hidden_states, relative_position_embeddings)
    q, k, v = (
        f(x).view(b, -1, self.num_heads, self.head_size).transpose(1, 2)
        for f, x in ((self.linear_q, rotated), (self.linear_k, rotated), (self.linear_v, hidden_states))
    )
    out = scaled_dot_product_attention(q, k, v)
    return self.linear_out(out.transpose(1, 2).reshape(b, -1, self.num_heads * self.head_size)), None


def _subsample(self: Any, x: Any) -> Any:
    """Conv2dSubsampling.forward (b, mel, time) → (b, time/4, dim), a piece of the song at a time."""
    import torch

    out = []
    n = x.shape[-1]
    for a in range(0, n, PIECE):
        lo, hi = max(0, a - CONTEXT), min(n, a + PIECE + CONTEXT)
        y = self.conv(x[:, None, :, lo:hi])
        b, c, f, t = y.shape
        skip = (a - lo) // 4
        y = y[..., skip : t if hi == n and a + PIECE >= n else skip + PIECE // 4]
        out.append(self.linear(y.permute(0, 3, 1, 2).reshape(b, -1, c * f)))
    return torch.cat(out, 1)


def _mel(self: Any, wave: Any) -> Any:
    """torchaudio MelSpectrogram.forward (b, samples) → (b, mel, frames), a piece at a time: each
    frame is its own window of samples, so cutting between frames changes nothing."""
    import torch

    spec = self.spectrogram
    n_fft, hop = spec.n_fft, spec.hop_length
    x = torch.nn.functional.pad(wave[:, None], (n_fft // 2, n_fft // 2), mode="reflect")[:, 0]  # center=True
    frames = 1 + (x.shape[-1] - n_fft) // hop
    spec.center = False
    return torch.cat([
        self.mel_scale(spec(x[:, a * hop : (min(a + PIECE, frames) - 1) * hop + n_fft]))
        for a in range(0, frames, PIECE)
    ], -1)  # fmt: skip


def lean_songformer(model: Any) -> Any:
    from types import MethodType

    import torch

    for enc in (model.muq.model, model.musicfm):
        conf = enc.conformer
        if conf.config.position_embeddings_type != "rotary":
            raise RuntimeError("lean_songformer knows only the rotary conformer")
        conf.layers = conf.layers[:READ_LAYER]
        conf.layer_norm = torch.nn.Identity()  # it would fall on the state that is read now
        for layer in conf.layers:
            layer.self_attn.forward = MethodType(_attention, layer.self_attn)
        enc.conv.forward = MethodType(_subsample, enc.conv)
        mel = enc.preprocessor_melspec_2048.mel_stft
        if not mel.spectrogram.center or mel.spectrogram.pad_mode != "reflect" or mel.spectrogram.pad:
            raise RuntimeError("lean_songformer knows only the centred, reflect-padded spectrogram")
        mel.forward = MethodType(_mel, mel)
    return model
