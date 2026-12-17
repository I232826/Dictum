Keyword-spotting model for the fork's wake word (`io/wake/sherpa/SherpaKwsDevice.kt`).

Source: `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01.tar.bz2` (not the `-mobile` one, which
crashes on CPU, see k2-fsa/sherpa-onnx#4443) from
https://github.com/k2-fsa/sherpa-onnx/releases/tag/kws-models
(archive SHA-256 f170013b4716e41b62b9bfd809687c207cef798ef9bc6534d524e17af9b6561a),
trained by the k2-fsa / icefall team on GigaSpeech. License: Apache-2.0.

Files were renamed (`*-epoch-12-avg-2-chunk-16-left-64*` -> `encoder.int8.onnx` etc.).
`unigram.vocab` (piece TAB log-probability) was extracted from the archive's `bpe.model`
(a SentencePiece *unigram* model) so that the app can tokenize wake phrases itself.
