package com.example.render

object BookShaders {

    val VERTEX_SHADER = """
        #version 300 es
        precision highp float;

        layout(location = 0) in vec2 aPageUV;
        layout(location = 1) in vec3 aBoxPos;
        layout(location = 2) in vec3 aBoxNormal;
        layout(location = 3) in vec2 aBoxUV;

        uniform mat4 uMVP;
        uniform mat4 uModel;
        uniform int uRenderMode; // 0 = resting page, 1 = turning page, 2 = 3D rigid/cover/desk mesh
        uniform float uSideSign; // +1.0 right, -1.0 left
        uniform float uPageWidth;
        uniform float uPageHeight;
        uniform float uBaseZ;
        uniform float uArchScale;
        uniform float uTurnProgress; // 0.0 = right, 1.0 = left
        uniform float uGrabY;        // -1.0 bottom .. +1.0 top
        uniform float uOpenProgress; // 0.0 closed .. 1.0 open

        out vec2 vTexCoord;
        out vec3 vWorldPos;
        out vec3 vWorldNormal;
        out float vSpineDist;
        out float vCurlAmount;

        float restArchZ(float u) {
            float s = max(u, 0.0001);
            // Pronounced photorealistic open-book page arch like a bound photobook
            return (0.145 * sin(3.14159265 * pow(s, 0.66)) + 0.016 * sin(6.2831853 * s)) * uArchScale;
        }

        float computeTangentAngle(float s, float v, float p, float grabY) {
            float diagonalLag = 0.34 * grabY * (v - 0.5) * sin(3.14159265 * p);
            float sEff = clamp(s + diagonalLag, 0.0, 1.0);
            float foldCenter = 1.38 - p * 1.76;
            float bendPhase = smoothstep(foldCenter - 0.35, foldCenter + 0.40, sEff);
            float hingePhase = smoothstep(0.16, 0.90, p);
            float theta = mix(0.0, 3.14159265, clamp(hingePhase * 0.36 + bendPhase * 0.90, 0.0, 1.0));
            return theta;
        }

        vec3 evalTurningPos(float u, float v) {
            const int STEPS = 16;
            float du = u / float(STEPS);
            float x = 0.0;
            float z = uBaseZ;
            for (int i = 0; i < STEPS; i++) {
                float sMid = (float(i) + 0.5) * du;
                float theta = computeTangentAngle(sMid, v, uTurnProgress, uGrabY);
                x += uPageWidth * cos(theta) * du;
                z += uPageWidth * sin(theta) * du;
            }
            float restBlend = 1.0 - sin(3.14159265 * uTurnProgress);
            z += restArchZ(u) * restBlend;

            float cornerWave = sin(3.14159265 * uTurnProgress);
            float y = (v - 0.5) * uPageHeight;
            float yTwist = y - 0.042 * uGrabY * (v - 0.5) * u * cornerWave;
            z += 0.085 * uGrabY * (v - 0.5) * u * cornerWave;
            return vec3(x, yTwist, z);
        }

        vec3 evalRestingPos(float u, float v) {
            float x = uSideSign * u * uPageWidth;
            float y = (v - 0.5) * uPageHeight;
            float z = uBaseZ + restArchZ(u);

            if (uSideSign < 0.0 && uOpenProgress < 0.999) {
                float closeAngle = (1.0 - uOpenProgress) * 3.14159265;
                float c = cos(closeAngle);
                float s = sin(closeAngle);
                float rx = x * c + z * s;
                float rz = -x * s + z * c;
                x = rx;
                z = rz;
            }
            return vec3(x, y, z);
        }

        void main() {
            if (uRenderMode == 2) {
                vec4 worldPos = uModel * vec4(aBoxPos, 1.0);
                vWorldPos = worldPos.xyz;
                vWorldNormal = normalize(mat3(uModel) * aBoxNormal);
                vTexCoord = aBoxUV;
                vSpineDist = 0.5;
                vCurlAmount = 0.0;
                gl_Position = uMVP * vec4(aBoxPos, 1.0);
                return;
            }

            float eps = 0.012;
            vec3 pos;
            vec3 posU;
            vec3 posV;

            if (uRenderMode == 1) {
                pos = evalTurningPos(aPageUV.x, aPageUV.y);
                posU = evalTurningPos(min(1.0, aPageUV.x + eps), aPageUV.y);
                posV = evalTurningPos(aPageUV.x, min(1.0, aPageUV.y + eps));
                vCurlAmount = sin(3.14159265 * uTurnProgress);
            } else {
                pos = evalRestingPos(aPageUV.x, aPageUV.y);
                posU = evalRestingPos(min(1.0, aPageUV.x + eps), aPageUV.y);
                posV = evalRestingPos(aPageUV.x, min(1.0, aPageUV.y + eps));
                vCurlAmount = 0.0;
            }

            vec3 dU = posU - pos;
            vec3 dV = posV - pos;
            if (aPageUV.x + eps > 1.0) {
                vec3 prevU = (uRenderMode == 1)
                    ? evalTurningPos(aPageUV.x - eps, aPageUV.y)
                    : evalRestingPos(aPageUV.x - eps, aPageUV.y);
                dU = pos - prevU;
            }
            if (aPageUV.y + eps > 1.0) {
                vec3 prevV = (uRenderMode == 1)
                    ? evalTurningPos(aPageUV.x, aPageUV.y - eps)
                    : evalRestingPos(aPageUV.x, aPageUV.y - eps);
                dV = pos - prevV;
            }

            vec3 localNormal = normalize(cross(dU, dV));
            if (uRenderMode == 0 && uSideSign < 0.0) {
                localNormal = -localNormal;
            }

            vec4 worldPos = uModel * vec4(pos, 1.0);
            vWorldPos = worldPos.xyz;
            vWorldNormal = normalize(mat3(uModel) * localNormal);

            float texU = (uRenderMode == 0 && uSideSign < 0.0) ? (1.0 - aPageUV.x) : aPageUV.x;
            vTexCoord = vec2(texU, 1.0 - aPageUV.y);
            vSpineDist = aPageUV.x;

            gl_Position = uMVP * vec4(pos, 1.0);
        }
    """.trimIndent()

    val FRAGMENT_SHADER = """
        #version 300 es
        precision highp float;

        uniform sampler2D uFrontTex;
        uniform sampler2D uBackTex;
        uniform int uRenderMode;
        uniform int uMaterialKind; // 0 = glossy paper, 1 = cloth cover, 2 = paper block edge, 3 = cast shadow, 4 = oak desk surface
        uniform float uTurnProgress;
        uniform float uFoldX;
        uniform float uGlossStrength;
        uniform float uOpenProgress;
        uniform vec3 uLightPos;
        uniform vec3 uCameraPos;
        uniform vec3 uTintColor;

        in vec2 vTexCoord;
        in vec3 vWorldPos;
        in vec3 vWorldNormal;
        in float vSpineDist;
        in float vCurlAmount;

        out vec4 fragColor;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        void main() {
            if (uMaterialKind == 3) {
                // Soft ambient + directional cast shadow on the desk beneath the open book
                float dx = abs(vTexCoord.x - 0.5) * 2.0;
                float dy = abs(vTexCoord.y - 0.5) * 2.0;
                float radial = length(vec2(dx * 0.92, dy * 0.96));
                float edge = smoothstep(1.06, 0.22, radial);
                float spineBoost = 0.72 + 0.28 * smoothstep(0.0, 0.25, abs(vTexCoord.x - 0.5));
                float alpha = edge * 0.48 * spineBoost;
                fragColor = vec4(0.08, 0.05, 0.03, alpha);
                return;
            }

            if (uMaterialKind == 4) {
                // Warm sunlit oak tabletop with subtle grain and window light shaft
                vec2 p = vWorldPos.xy * vec2(2.2, 14.0);
                float grain = sin(p.y + sin(p.x * 1.7) * 2.2) * 0.5 + 0.5;
                float fineGrain = sin(p.y * 4.5 + hash21(floor(p * 8.0)) * 0.4) * 0.5 + 0.5;
                vec3 woodDark = vec3(0.54, 0.39, 0.27);
                vec3 woodLight = vec3(0.69, 0.52, 0.37);
                vec3 baseWood = mix(woodDark, woodLight, grain * 0.72 + fineGrain * 0.28);

                // Warm sunlit window streak across the desk (like Screenshot 2)
                float beam = smoothstep(1.6, -0.3, vWorldPos.x * 0.55 - vWorldPos.y * 0.85);
                float sunBand = exp(-pow((vWorldPos.x * 0.45 + vWorldPos.y * 0.65 - 0.25) * 1.4, 2.0));
                vec3 sunlit = baseWood * (0.76 + 0.26 * beam) + vec3(0.14, 0.10, 0.05) * sunBand;

                // Soft book contact darkening under the book footprint
                float bookFootX = smoothstep(1.35, 0.45, abs(vWorldPos.x)) * uOpenProgress +
                                  smoothstep(0.85, 0.15, abs(vWorldPos.x - 0.5)) * (1.0 - uOpenProgress);
                float bookFootY = smoothstep(0.95, 0.35, abs(vWorldPos.y));
                float tableAO = 1.0 - 0.28 * clamp(bookFootX, 0.0, 1.0) * bookFootY;

                // Subtle tabletop glossy sheen from window light
                vec3 L = normalize(uLightPos - vWorldPos);
                vec3 V = normalize(uCameraPos - vWorldPos);
                vec3 H = normalize(L + V);
                float woodSpec = pow(max(dot(vec3(0.0, 0.0, 1.0), H), 0.0), 18.0) * 0.11;

                fragColor = vec4(clamp(sunlit * tableAO + vec3(woodSpec), 0.0, 1.0), 1.0);
                return;
            }

            vec3 N = normalize(vWorldNormal);
            vec2 uv = vTexCoord;
            vec4 texSample;

            if (uRenderMode == 1) {
                if (gl_FrontFacing) {
                    texSample = texture(uFrontTex, uv);
                } else {
                    N = -N;
                    vec2 backUV = vec2(1.0 - uv.x, uv.y);
                    texSample = texture(uBackTex, backUV);
                }
            } else {
                texSample = texture(uFrontTex, uv);
            }

            vec3 albedo = texSample.rgb;
            if (uMaterialKind == 1) {
                float weave = sin(uv.x * 280.0) * sin(uv.y * 340.0) * 0.022;
                albedo = mix(albedo, albedo * uTintColor, 0.20) + weave;
            } else if (uMaterialKind == 2) {
                float layers = sin(uv.x * 210.0 + uv.y * 210.0) * 0.042;
                albedo = vec3(0.92, 0.89, 0.84) + layers;
            }

            vec3 L = normalize(uLightPos - vWorldPos);
            vec3 L2 = normalize(vec3(2.2, 0.9, 2.5) - vWorldPos);
            vec3 V = normalize(uCameraPos - vWorldPos);
            vec3 H = normalize(L + V);
            vec3 H2 = normalize(L2 + V);

            float diff = max(dot(N, L), 0.0);
            float fillDiff = max(dot(N, L2), 0.0) * 0.28;

            // Photorealistic glossy photo-paper reflection & soft studio sheen
            float shininess = (uMaterialKind == 0) ? 46.0 : 14.0;
            float spec1 = pow(max(dot(N, H), 0.0), shininess);
            float spec2 = pow(max(dot(N, H2), 0.0), 16.0) * 0.38;
            float fresnel = pow(1.0 - max(dot(N, V), 0.0), 2.8);
            float specStrength = (uMaterialKind == 0)
                ? (0.34 + 0.30 * fresnel) * uGlossStrength
                : 0.08;
            vec3 specular = vec3(1.0, 0.97, 0.92) * (spec1 + spec2) * specStrength;

            // Curved gutter shadow & realistic ambient occlusion near spine
            float gutterAO = (uMaterialKind == 0)
                ? mix(0.56, 1.0, smoothstep(0.0, 0.16, vSpineDist))
                : 1.0;

            // Dynamic shadow cast by curling page onto pages underneath
            float turnShadow = 1.0;
            if (uRenderMode == 0 && vCurlAmount < 0.01 && uTurnProgress > 0.01 && uTurnProgress < 0.99) {
                float distToFold = abs(vWorldPos.x - uFoldX);
                float shadowBand = exp(-distToFold * distToFold * 11.0) * sin(3.14159265 * uTurnProgress);
                turnShadow = 1.0 - 0.36 * shadowBand;
            }

            // Bright crisp paper edge catch-light on curling sheet perimeter
            float rimLight = 0.0;
            if (uRenderMode == 1 && (vSpineDist > 0.982 || uv.y < 0.014 || uv.y > 0.986)) {
                rimLight = 0.12;
            }

            vec3 ambient = albedo * 0.54;
            vec3 lit = ambient + albedo * (diff * 0.50 + fillDiff) + specular + vec3(rimLight);
            lit *= gutterAO * turnShadow;

            fragColor = vec4(clamp(lit, 0.0, 1.0), 1.0);
        }
    """.trimIndent()
}
