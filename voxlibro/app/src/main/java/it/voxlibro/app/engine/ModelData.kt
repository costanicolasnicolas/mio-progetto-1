package it.voxlibro.app.engine

// Generato da tools/genera_catalogo.py: non modificare a mano.
internal object ModelData {
    val packs = listOf(
        ModelPack("pocket-it", 1, "Narratore", EngineKind.POCKET, "Alta qualità. Pocket TTS italiano, 24 kHz.", "CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/",
            "Pocket TTS di Kyutai (pesi ufficiali 2026), grafi ONNX di KevinAHM. Convertito e compresso in int8 per VoxLibro.", listOf(
                ModelFile("alba.vox", 3121160L, "e5ca5cfa556e39fb136cb05e776960866c49b02640d1b4257e62b8c4aa0c80e1"),
                ModelFile("anna.vox", 3809288L, "8d0202ac582c2d62af343382b52af7e3187fa8c8cb39a0d9cb0d7e44aeafa83f"),
                ModelFile("azelma.vox", 3588104L, "61b05e40d9b404bb268b1c3f19b175b8b75b027fa057090e5db2c134bf89e3fd"),
                ModelFile("caro_davy.vox", 2531336L, "de4a3dcf03c6fa653d21bc6cb855148bd6217f31471129aa5b7e9535dd30b772"),
                ModelFile("charles.vox", 3096584L, "29361d6527247a1eb31bf26b6e173aff5a690abd4b85b6dc940c7c68ca525c4f"),
                ModelFile("decoder.onnx", 22730197L, "01a71d652365add4ec8011d380201003e04d8833bd94f0df5d48150ffa68635a"),
                ModelFile("decoder_state.txt", 983L, "54aa2ee90db8f7bebe3fa038e9ba1af1dd62b155021cbc665edb228449a72768"),
                ModelFile("giovanni.vox", 2064392L, "4f98ee8662c41309fa161d35e51e666369fecc4fdc0f8fc1e7f28e4215d62031"),
                ModelFile("jane.vox", 3661832L, "c616701402a90f43894bc96214d5ea235d674c193269fadfb730ccefa3842c0d"),
                ModelFile("lm_flow.onnx", 10061812L, "4566baf65e1ee5d67dd230023ea093ec490d76bdf62875d016aab548abd5cd4b"),
                ModelFile("lm_main.onnx", 76461427L, "c489c8395ee69e8455b516173516c62bf926284208247071d5c19244b898d119"),
                ModelFile("michael.vox", 3563528L, "949c932d785a423635cf1e5b17428f96855d5924ca89e4026a3d6a6115f92e3b"),
                ModelFile("stuart_bell.vox", 2531336L, "3dd8faeb1c43ef7e51fa19ee755db8605fb21b3bac2f1e3f17dc6dd1b3594aa2"),
                ModelFile("text_conditioner.onnx", 16388344L, "b795523807b7d8bbc8caaadca458eb3810a4c160ef07b9250543c4657cdb65e3"),
                ModelFile("tokenizer.bin", 48254L, "bdfadbdf2b53503a69392297fe6221ef17590f4c0ce022e6bf6ec8a09c40f858"),
                ModelFile("vera.vox", 3342344L, "0e0aa193b575938faad151ba9ba2edeb4a0a2d2acc503ac248df270993150f14"),
            )),
        ModelPack("supertonic-3", 1, "Veloce", EngineKind.SUPERTONIC, "Più rapido, per telefoni meno potenti. Supertonic 3, 44 kHz.", "OpenRAIL-M", "https://huggingface.co/Supertone/supertonic-3/blob/main/LICENSE",
            "Supertonic 3 di Supertone Inc., conversione int8 di k2-fsa. Uso soggetto alle restrizioni dell'allegato A della licenza.", listOf(
                ModelFile("duration_predictor.onnx", 3700147L, "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db", "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/duration_predictor.int8.onnx"),
                ModelFile("text_encoder.onnx", 36416150L, "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff", "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/text_encoder.int8.onnx"),
                ModelFile("vector_estimator.onnx", 78400833L, "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd", "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/vector_estimator.int8.onnx"),
                ModelFile("vocoder.onnx", 25991073L, "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152", "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/vocoder.int8.onnx"),
                ModelFile("unicode_indexer.bin", 262144L, "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30", "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/unicode_indexer.bin"),
                ModelFile("voice.bin", 517168L, "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8", "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/voice.bin"),
            )),
    )

    val voices = listOf(
        Voice("pk-stuart_bell", "Stefano", false, listOf("Maschile", "Narrativa"), "La più naturale nei confronti alla cieca. Timbro maschile medio, ritmo da narratore.", "pocket-it", "CC0 (Voice-Zero)", file = "stuart_bell", charsPerSecond = 13.7),
        Voice("pk-caro_davy", "Carola", true, listOf("Femminile", "Narrativa"), "La migliore voce femminile. Timbro medio-basso, lettura distesa.", "pocket-it", "CC0 (Voice-Zero)", file = "caro_davy", charsPerSecond = 12.9),
        Voice("pk-alba", "Alberto", false, listOf("Maschile", "Narrativa"), "Voce maschile rilassata, la più precisa nella pronuncia.", "pocket-it", "CC BY 4.0 (Alba MacKenna)", file = "alba", charsPerSecond = 13.7),
        Voice("pk-giovanni", "Giovanni", false, listOf("Maschile", "Madrelingua"), "L'unica ricavata da un parlante italiano.", "pocket-it", "CC0 (Common Voice)", file = "giovanni", charsPerSecond = 12.6),
        Voice("pk-charles", "Carlo", false, listOf("Maschile", "Profonda"), "Maschile, la più grave del catalogo.", "pocket-it", "CC BY 4.0 (VCTK)", file = "charles", charsPerSecond = 12.8),
        Voice("pk-michael", "Michele", false, listOf("Maschile", "Profonda"), "Maschile grave, ritmo regolare.", "pocket-it", "CC BY 4.0 (VCTK)", file = "michael", charsPerSecond = 13.2),
        Voice("pk-azelma", "Adele", true, listOf("Femminile", "Chiara"), "Femminile, timbro alto e nitido.", "pocket-it", "CC BY 4.0 (VCTK)", file = "azelma", charsPerSecond = 13.0),
        Voice("pk-vera", "Vera", true, listOf("Femminile", "Chiara"), "Femminile, tono sobrio.", "pocket-it", "CC BY 4.0 (VCTK)", file = "vera", charsPerSecond = 13.6),
        Voice("pk-anna", "Anna", true, listOf("Femminile", "Chiara"), "Femminile, intonazione regolare.", "pocket-it", "CC BY 4.0 (VCTK)", file = "anna", charsPerSecond = 13.6),
        Voice("pk-jane", "Gianna", true, listOf("Femminile", "Chiara"), "Femminile, lettura pacata.", "pocket-it", "CC BY 4.0 (VCTK)", file = "jane", charsPerSecond = 12.6),
        Voice("st-0", "Sara", true, listOf("Femminile", "Veloce"), "Femminile, timbro pulito a 44 kHz.", "supertonic-3", "OpenRAIL-M", speaker = 0, charsPerSecond = 13.8),
        Voice("st-2", "Elena", true, listOf("Femminile", "Veloce"), "Femminile, lettura scorrevole.", "supertonic-3", "OpenRAIL-M", speaker = 2, charsPerSecond = 13.8),
        Voice("st-6", "Marco", false, listOf("Maschile", "Veloce"), "Maschile grave. Può sbagliare alcune pronunce.", "supertonic-3", "OpenRAIL-M", speaker = 6, charsPerSecond = 13.8),
    )
}
