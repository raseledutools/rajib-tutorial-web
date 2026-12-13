# Rocketbox avatars for the Arena (not packaged in the APK yet)

Six business avatars from Microsoft Rocketbox (MIT, see LICENSE-Rocketbox-MIT.md; keep that file with them):
Business_Male_01, _02, _04, _05, Business_Female_01, _04. Each is 0.4-0.9 MB (textures 512px, hair/lash alpha-masked).

- Rig: 3ds Max Biped ("Bip01 ..."), T-pose, ~1.75 m, faces +z, +x = Left.
- Face is bone-driven (no morph targets): Bip01 MJaw (mouth), Bip01 L/R EyeBlinkTop/Bottom (blinks), eyebrows, mouth corners, cheeks, eyes.
- Source: github.com/microsoft/Microsoft-Rocketbox (Assets/Avatars/Professions). build.py converts FBX -> GLB (npm fbx2gltf) and shrinks textures.
- To use them in the Arena, arena_glb.js needs a bone-name map (Bip01 -> Head/Spine/Arm...) and a T-pose arm lowering; the current rig is the Ready Player Me one.
