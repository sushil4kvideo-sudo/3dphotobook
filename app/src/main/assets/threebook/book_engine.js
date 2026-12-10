import * as THREE from './vendor/three.module.min.js';
import { OrbitControls } from './vendor/OrbitControls.js';

/**
 * Three.js SkinnedMesh 3D Photo Album Engine
 * Features:
 * - World-space Z stacking & lift arcs (prevents back/turned page Z-inversion & spine detachment)
 * - Exact monotonic skin weights at fore-edge vertices (no torn corner mesh)
 * - Nested hardcover + symmetrical inner photo leaves (clean hardcover lip on all spreads)
 * - Responsive aspect-aware studio camera framing (full open spread visible on portrait phones)
 * - Clearcoat glossy printed photo paper lighting & soft desk shadow grounding
 */

const PAGE_WIDTH = 1.28;
const PAGE_HEIGHT = 1.72;
const PAGE_DEPTH = 0.0055;
const COVER_WIDTH = 1.34;
const COVER_HEIGHT = 1.79;
const COVER_DEPTH = 0.022;
const PAGE_SEGMENTS = 24;
const PAGE_HEIGHT_SEGMENTS = 6;

const BASE_SHEET_SLOT_STEP = 0.0078;
const COVER_CLEARANCE = 0.019;
let activeSlotStep = BASE_SHEET_SLOT_STEP;

const container = document.getElementById('canvas-container');
const loadingBadge = document.getElementById('loading-badge');

const scene = new THREE.Scene();

const camera = new THREE.PerspectiveCamera(
  44,
  window.innerWidth / Math.max(window.innerHeight, 1),
  0.05,
  90
);

const renderer = new THREE.WebGLRenderer({
  antialias: true,
  alpha: true,
  powerPreference: 'high-performance',
});
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.setSize(window.innerWidth, window.innerHeight);
renderer.shadowMap.enabled = true;
renderer.shadowMap.type = THREE.PCFSoftShadowMap;
renderer.toneMapping = THREE.ACESFilmicToneMapping;
renderer.toneMappingExposure = 1.06;
renderer.outputColorSpace = THREE.SRGBColorSpace;
container.appendChild(renderer.domElement);

// Studio Lighting for glossy paper clearcoat highlights & natural gutter shadows
const ambientLight = new THREE.AmbientLight(0xfff5ec, 0.92);
scene.add(ambientLight);

const hemiLight = new THREE.HemisphereLight(0xfffaf4, 0xcab49e, 0.72);
scene.add(hemiLight);

const keyLight = new THREE.DirectionalLight(0xfff6ed, 2.15);
keyLight.position.set(2.3, 4.4, 4.1);
keyLight.castShadow = true;
keyLight.shadow.mapSize.width = 2048;
keyLight.shadow.mapSize.height = 2048;
keyLight.shadow.camera.near = 1.0;
keyLight.shadow.camera.far = 14.0;
keyLight.shadow.camera.left = -2.6;
keyLight.shadow.camera.right = 2.6;
keyLight.shadow.camera.top = 2.6;
keyLight.shadow.camera.bottom = -2.6;
keyLight.shadow.bias = -0.00035;
keyLight.shadow.normalBias = 0.012;
scene.add(keyLight);

const fillLight = new THREE.DirectionalLight(0xeef5ff, 0.68);
fillLight.position.set(-3.2, 2.6, 2.8);
scene.add(fillLight);

const rimLight = new THREE.SpotLight(0xffe7cf, 1.5, 14, Math.PI / 4, 0.55, 1.1);
rimLight.position.set(0.0, 3.8, -2.9);
scene.add(rimLight);

// Grounded studio surface & soft shadow catcher directly under the book
const FLOOR_Y = -COVER_HEIGHT * 0.5 - 0.14;
const shadowPlaneGeo = new THREE.PlaneGeometry(36, 36);
shadowPlaneGeo.rotateX(-Math.PI / 2);
const shadowPlaneMat = new THREE.ShadowMaterial({
  color: 0x2a1910,
  opacity: 0.24,
});
const shadowPlane = new THREE.Mesh(shadowPlaneGeo, shadowPlaneMat);
shadowPlane.position.y = FLOOR_Y;
shadowPlane.receiveShadow = true;
scene.add(shadowPlane);

const deskRingGeo = new THREE.CircleGeometry(2.75, 64);
deskRingGeo.rotateX(-Math.PI / 2);
const deskRingMat = new THREE.MeshStandardMaterial({
  color: 0xdcc6af,
  roughness: 0.88,
  metalness: 0.0,
  transparent: true,
  opacity: 0.30,
});
const deskRing = new THREE.Mesh(deskRingGeo, deskRingMat);
deskRing.position.y = FLOOR_Y - 0.004;
deskRing.receiveShadow = true;
scene.add(deskRing);
deskRing.visible = false;

// Procedural sunlit warm oak surface for Desk presets
const woodCanvas = document.createElement('canvas');
woodCanvas.width = 1024;
woodCanvas.height = 1024;
const woodCtx = woodCanvas.getContext('2d');
const woodGradient = woodCtx.createLinearGradient(0, 0, 1024, 1024);
woodGradient.addColorStop(0, '#a4704b');
woodGradient.addColorStop(0.45, '#7c4e33');
woodGradient.addColorStop(1, '#b68058');
woodCtx.fillStyle = woodGradient;
woodCtx.fillRect(0, 0, 1024, 1024);
for (let i = 0; i < 320; i++) {
  const y = (i / 320) * 1024;
  woodCtx.strokeStyle = i % 5 === 0 ? 'rgba(46,24,12,0.22)' : 'rgba(244,198,150,0.11)';
  woodCtx.lineWidth = i % 7 === 0 ? 3.0 : 1.1;
  woodCtx.beginPath();
  woodCtx.moveTo(0, y);
  woodCtx.bezierCurveTo(280, y - 8 + Math.sin(i * 0.7) * 8, 720, y + 8, 1024, y - 3);
  woodCtx.stroke();
}
const woodTexture = new THREE.CanvasTexture(woodCanvas);
woodTexture.wrapS = THREE.RepeatWrapping;
woodTexture.wrapT = THREE.RepeatWrapping;
woodTexture.repeat.set(6, 6);
woodTexture.colorSpace = THREE.SRGBColorSpace;
const deskSurfaceGeo = new THREE.PlaneGeometry(40, 40);
deskSurfaceGeo.rotateX(-Math.PI / 2);
const deskSurface = new THREE.Mesh(
  deskSurfaceGeo,
  new THREE.MeshStandardMaterial({
    map: woodTexture,
    color: 0xffffff,
    roughness: 0.74,
    metalness: 0.02,
  })
);
deskSurface.position.y = FLOOR_Y - 0.012;
deskSurface.receiveShadow = true;
deskSurface.visible = false;
scene.add(deskSurface);

// Diagonal warm sunlight window-beam overlay for Sunlit Desk & Sunlit Held presets
const sunbeamCanvas = document.createElement('canvas');
sunbeamCanvas.width = 512;
sunbeamCanvas.height = 512;
const sunCtx = sunbeamCanvas.getContext('2d');
sunCtx.fillStyle = '#cfc5b6';
sunCtx.fillRect(0, 0, 512, 512);
const beamGrad = sunCtx.createLinearGradient(0, 512, 512, 0);
beamGrad.addColorStop(0.0, '#cfc5b6');
beamGrad.addColorStop(0.24, '#d3c9ba');
beamGrad.addColorStop(0.32, '#f8f0e2');
beamGrad.addColorStop(0.68, '#faf2e5');
beamGrad.addColorStop(0.78, '#d4cab9');
beamGrad.addColorStop(1.0, '#c8beb0');
sunCtx.fillStyle = beamGrad;
sunCtx.fillRect(0, 0, 512, 512);
const sunbeamTex = new THREE.CanvasTexture(sunbeamCanvas);
sunbeamTex.colorSpace = THREE.SRGBColorSpace;
const sunlitFloorGeo = new THREE.PlaneGeometry(36, 36);
sunlitFloorGeo.rotateX(-Math.PI / 2);
const sunlitFloor = new THREE.Mesh(
  sunlitFloorGeo,
  new THREE.MeshStandardMaterial({
    map: sunbeamTex,
    roughness: 0.92,
    metalness: 0.0,
  })
);
sunlitFloor.position.y = FLOOR_Y - 0.015;
sunlitFloor.receiveShadow = true;
sunlitFloor.visible = false;
scene.add(sunlitFloor);

// Subtle sunlit desk window-streak highlight
const deskSunCanvas = document.createElement('canvas');
deskSunCanvas.width = 512;
deskSunCanvas.height = 512;
const dsCtx = deskSunCanvas.getContext('2d');
dsCtx.clearRect(0, 0, 512, 512);
const dsGrad = dsCtx.createLinearGradient(0, 0, 512, 512);
dsGrad.addColorStop(0.0, 'rgba(255,235,195,0.0)');
dsGrad.addColorStop(0.28, 'rgba(255,235,195,0.22)');
dsGrad.addColorStop(0.45, 'rgba(255,235,195,0.04)');
dsGrad.addColorStop(0.60, 'rgba(255,235,195,0.20)');
dsGrad.addColorStop(0.85, 'rgba(255,235,195,0.0)');
dsCtx.fillStyle = dsGrad;
dsCtx.fillRect(0, 0, 512, 512);
const deskSunTex = new THREE.CanvasTexture(deskSunCanvas);
deskSunTex.colorSpace = THREE.SRGBColorSpace;
const deskSunGeo = new THREE.PlaneGeometry(14, 14);
deskSunGeo.rotateX(-Math.PI / 2);
const deskSunOverlay = new THREE.Mesh(
  deskSunGeo,
  new THREE.MeshBasicMaterial({
    map: deskSunTex,
    transparent: true,
    depthWrite: false,
  })
);
deskSunOverlay.position.set(0, FLOOR_Y - 0.008, -0.8);
deskSunOverlay.visible = false;
scene.add(deskSunOverlay);

// 3D Desk Props (stacked hardcover books, reading glasses, espresso cup) for SUNLIT_DESK
const deskPropsGroup = new THREE.Group();
deskPropsGroup.position.y = FLOOR_Y;
deskPropsGroup.visible = false;
scene.add(deskPropsGroup);

function buildDeskProps() {
  // 1. Stack of 2 closed hardcover photo albums in the background
  const stackGroup = new THREE.Group();
  stackGroup.position.set(-0.08, 0, -1.82);

  const bottomCoverMat = new THREE.MeshStandardMaterial({ color: 0xc8c2b6, roughness: 0.72, metalness: 0.02 });
  const topCoverMat = new THREE.MeshStandardMaterial({ color: 0xa5bbb4, roughness: 0.70, metalness: 0.02 });
  const stackPaperMat = new THREE.MeshStandardMaterial({ color: 0xf6f0e4, roughness: 0.85 });
  const foilMat = new THREE.MeshStandardMaterial({ color: 0x5d6e68, roughness: 0.4, metalness: 0.25 });

  // Bottom book
  const b1Cover = new THREE.Mesh(new THREE.BoxGeometry(1.78, 0.13, 1.28), bottomCoverMat);
  b1Cover.position.y = 0.065;
  b1Cover.castShadow = true;
  b1Cover.receiveShadow = true;
  stackGroup.add(b1Cover);
  const b1Paper = new THREE.Mesh(new THREE.BoxGeometry(1.73, 0.095, 1.23), stackPaperMat);
  b1Paper.position.set(0.025, 0.065, 0);
  stackGroup.add(b1Paper);

  // Top book (sage linen)
  const topBook = new THREE.Group();
  topBook.position.set(0.04, 0.13, 0.03);
  topBook.rotation.y = 0.045;
  const b2Cover = new THREE.Mesh(new THREE.BoxGeometry(1.66, 0.115, 1.18), topCoverMat);
  b2Cover.position.y = 0.0575;
  b2Cover.castShadow = true;
  b2Cover.receiveShadow = true;
  topBook.add(b2Cover);
  const b2Paper = new THREE.Mesh(new THREE.BoxGeometry(1.61, 0.082, 1.13), stackPaperMat);
  b2Paper.position.set(0.025, 0.0575, 0);
  topBook.add(b2Paper);
  const b2TitleBar = new THREE.Mesh(new THREE.BoxGeometry(0.48, 0.004, 0.06), foilMat);
  b2TitleBar.position.set(0, 0.116, -0.08);
  topBook.add(b2TitleBar);
  const b2SubBar = new THREE.Mesh(new THREE.BoxGeometry(0.68, 0.004, 0.045), foilMat);
  b2SubBar.position.set(0, 0.116, 0.01);
  topBook.add(b2SubBar);
  stackGroup.add(topBook);
  deskPropsGroup.add(stackGroup);

  // 2. Reading glasses on the left side of the desk
  const glassesGroup = new THREE.Group();
  glassesGroup.position.set(-1.75, 0.022, -1.08);
  glassesGroup.rotation.y = 0.42;
  const frameMat = new THREE.MeshStandardMaterial({ color: 0x261a14, roughness: 0.32, metalness: 0.15 });
  const lensMat = new THREE.MeshPhysicalMaterial({
    color: 0xffffff,
    roughness: 0.06,
    transparent: true,
    opacity: 0.25,
    clearcoat: 1.0,
  });

  const leftRim = new THREE.Mesh(new THREE.TorusGeometry(0.11, 0.015, 10, 28), frameMat);
  leftRim.rotation.x = Math.PI / 2;
  leftRim.position.x = -0.14;
  leftRim.castShadow = true;
  glassesGroup.add(leftRim);

  const rightRim = new THREE.Mesh(new THREE.TorusGeometry(0.11, 0.015, 10, 28), frameMat);
  rightRim.rotation.x = Math.PI / 2;
  rightRim.position.x = 0.14;
  rightRim.castShadow = true;
  glassesGroup.add(rightRim);

  const leftLens = new THREE.Mesh(new THREE.CircleGeometry(0.10, 24), lensMat);
  leftLens.rotation.x = -Math.PI / 2;
  leftLens.position.set(-0.14, 0.002, 0);
  glassesGroup.add(leftLens);

  const rightLens = new THREE.Mesh(new THREE.CircleGeometry(0.10, 24), lensMat);
  rightLens.rotation.x = -Math.PI / 2;
  rightLens.position.set(0.14, 0.002, 0);
  glassesGroup.add(rightLens);

  const bridge = new THREE.Mesh(new THREE.CylinderGeometry(0.01, 0.01, 0.075, 8), frameMat);
  bridge.rotation.z = Math.PI / 2;
  glassesGroup.add(bridge);

  const armGeo = new THREE.CylinderGeometry(0.009, 0.007, 0.42, 8);
  armGeo.rotateX(Math.PI / 2);
  const leftArm = new THREE.Mesh(armGeo, frameMat);
  leftArm.position.set(-0.24, 0, -0.21);
  leftArm.rotation.y = 0.16;
  leftArm.castShadow = true;
  glassesGroup.add(leftArm);

  const rightArm = new THREE.Mesh(armGeo, frameMat);
  rightArm.position.set(0.24, 0, -0.21);
  rightArm.rotation.y = -0.16;
  rightArm.castShadow = true;
  glassesGroup.add(rightArm);
  deskPropsGroup.add(glassesGroup);

  // 3. White ceramic coffee cup on the right side of the desk
  const cupGroup = new THREE.Group();
  cupGroup.position.set(1.82, 0, -0.96);
  const ceramicMat = new THREE.MeshPhysicalMaterial({
    color: 0xf7f3ec,
    roughness: 0.22,
    clearcoat: 0.7,
    clearcoatRoughness: 0.15,
  });
  const coffeeMat = new THREE.MeshPhysicalMaterial({
    color: 0x26140c,
    roughness: 0.10,
    clearcoat: 0.9,
  });

  const cupBody = new THREE.Mesh(new THREE.CylinderGeometry(0.165, 0.122, 0.24, 30), ceramicMat);
  cupBody.position.y = 0.12;
  cupBody.castShadow = true;
  cupBody.receiveShadow = true;
  cupGroup.add(cupBody);

  const coffeeDisc = new THREE.Mesh(new THREE.CircleGeometry(0.146, 26), coffeeMat);
  coffeeDisc.rotation.x = -Math.PI / 2;
  coffeeDisc.position.y = 0.241;
  cupGroup.add(coffeeDisc);

  const cupHandle = new THREE.Mesh(new THREE.TorusGeometry(0.068, 0.017, 10, 22, Math.PI * 1.18), ceramicMat);
  cupHandle.rotation.z = -Math.PI * 0.58;
  cupHandle.position.set(0.155, 0.125, 0);
  cupHandle.castShadow = true;
  cupGroup.add(cupHandle);
  deskPropsGroup.add(cupGroup);
}
buildDeskProps();

// OrbitControls for 3D camera rotation, tilt, and zoom
const controls = new OrbitControls(camera, renderer.domElement);
controls.enableDamping = true;
controls.dampingFactor = 0.07;
controls.enablePan = false;
controls.minPolarAngle = 0.12;
controls.maxPolarAngle = Math.PI * 0.48;
controls.target.set(0, -0.03, 0);

function getBaseCameraDistance() {
  const w = Math.max(window.innerWidth, 1);
  const h = Math.max(window.innerHeight, 1);
  const aspect = w / h;
  camera.fov = aspect < 0.85 ? 46 : 40;
  camera.aspect = aspect;
  camera.updateProjectionMatrix();

  const tanHalfV = Math.tan(THREE.MathUtils.degToRad(camera.fov * 0.5));
  const tanHalfH = tanHalfV * aspect;

  // Open hardcover span is ~2.74; fit 3.16 horizontally so full left & right pages never clip
  const targetSpanX = aspect < 0.85 ? 3.14 : 3.35;
  const targetSpanY = 2.38;

  const distForWidth = (targetSpanX * 0.5) / Math.max(tanHalfH, 0.05);
  const distForHeight = (targetSpanY * 0.5) / Math.max(tanHalfV, 0.05);
  return Math.max(distForWidth, distForHeight, 3.7);
}

function applyCameraSpherical(yawDeg, pitchDeg, distance) {
  const phi = THREE.MathUtils.degToRad(Math.max(8, Math.min(84, 90 - pitchDeg)));
  const theta = THREE.MathUtils.degToRad(yawDeg);
  const sph = new THREE.Spherical(distance, phi, theta);
  const pos = new THREE.Vector3().setFromSpherical(sph).add(controls.target);
  camera.position.copy(pos);
  controls.update();
}

function updateResponsiveFraming(resetPosition = false) {
  const baseDist = getBaseCameraDistance();
  controls.minDistance = Math.max(1.9, baseDist * 0.42);
  controls.maxDistance = Math.max(8.5, baseDist * 1.85);
  if (resetPosition) {
    applyCameraSpherical(-8, 28, baseDist);
  } else {
    const offset = camera.position.clone().sub(controls.target);
    const clampedLen = THREE.MathUtils.clamp(offset.length(), controls.minDistance, controls.maxDistance);
    offset.setLength(clampedLen);
    camera.position.copy(controls.target).add(offset);
    controls.update();
  }
}

updateResponsiveFraming(true);

// Root group for gentle studio presentation tilt + book assembly
const bookStageGroup = new THREE.Group();
bookStageGroup.rotation.x = -0.06;
scene.add(bookStageGroup);

const bookPivotGroup = new THREE.Group();
bookStageGroup.add(bookPivotGroup);

// Minimalist sculpted hands gripping ONLY outer hardcover rims for SUNLIT_HANDHELD
const handsGroup = new THREE.Group();
handsGroup.visible = false;
bookPivotGroup.add(handsGroup);

function buildReaderHands() {
  const skinMat = new THREE.MeshStandardMaterial({
    color: 0xdcb090,
    roughness: 0.60,
    metalness: 0.0,
  });

  function makeHand(sideSign, yOffset) {
    const hand = new THREE.Group();
    // Place strictly at outer cover rim so photo pages stay 100% unobstructed
    hand.position.set(sideSign * (COVER_WIDTH + 0.015), yOffset, 0.015);

    const thumb = new THREE.Mesh(new THREE.CapsuleGeometry(0.044, 0.145, 8, 16), skinMat);
    thumb.position.set(-sideSign * 0.032, 0.08, 0.065);
    thumb.rotation.z = sideSign * 0.24;
    thumb.rotation.x = -0.18;
    thumb.castShadow = true;
    thumb.receiveShadow = true;
    hand.add(thumb);

    const palmEdge = new THREE.Mesh(new THREE.CapsuleGeometry(0.065, 0.22, 8, 16), skinMat);
    palmEdge.position.set(sideSign * 0.048, -0.07, -0.035);
    palmEdge.rotation.z = -sideSign * 0.14;
    palmEdge.castShadow = true;
    palmEdge.receiveShadow = true;
    hand.add(palmEdge);

    for (let f = 0; f < 3; f++) {
      const finger = new THREE.Mesh(new THREE.CapsuleGeometry(0.034, 0.12, 6, 12), skinMat);
      finger.position.set(-sideSign * 0.02, -0.03 - f * 0.072, -0.055);
      finger.rotation.z = sideSign * 1.32;
      finger.castShadow = true;
      hand.add(finger);
    }
    return hand;
  }

  handsGroup.add(makeHand(-1, -0.44));
  handsGroup.add(makeHand(1, 0.10));
}
buildReaderHands();

let viewPresetLiftY = 0.045;
let currentFanSpread = 0.0;
let activeShowHands = false;

const viewPresets = {
  STUDIO_FAN: {
    yaw: 0, pitch: 20, zoom: 1.08, lift: 0.01,
    rotation: [-0.03, 0, 0],
    background: 'radial-gradient(circle at 50% 42%, #fdf0e6 0%, #f5dfd0 64%, #ebd0bd 100%)',
    ambient: 0.98, hemisphere: 0.78, key: 2.25, fill: 0.68, rim: 1.65,
    exposure: 1.09, shadow: 0.28, table: false, showDeskProps: false,
    showSunlitFloor: false, showHands: false, fanSpread: 1.0,
    keyColor: 0xfff5ec, fillColor: 0xf4f7ff,
    keyPos: [1.8, 4.2, 4.3]
  },
  SUNLIT_DESK: {
    yaw: -20, pitch: 34, zoom: 0.90, lift: -0.075,
    rotation: [-0.03, 0.10, 0],
    background: 'linear-gradient(155deg, #533626 0%, #865c40 52%, #3d281d 100%)',
    ambient: 0.86, hemisphere: 0.66, key: 2.45, fill: 0.45, rim: 1.30,
    exposure: 1.05, shadow: 0.34, table: true, showDeskProps: true,
    showSunlitFloor: false, showHands: false, fanSpread: 0.12,
    keyColor: 0xffdca4, fillColor: 0xffe8d2,
    keyPos: [-2.8, 4.6, 2.8]
  },
  SUNLIT_HANDHELD: {
    yaw: -2, pitch: 52, zoom: 1.14, lift: 0.06,
    rotation: [-0.18, 0.02, 0.05],
    background: 'linear-gradient(135deg, #cfc5b6 0%, #f7efe2 48%, #c9bfb0 100%)',
    ambient: 1.04, hemisphere: 0.84, key: 2.55, fill: 0.72, rim: 1.15,
    exposure: 1.12, shadow: 0.30, table: false, showDeskProps: false,
    showSunlitFloor: true, showHands: true, fanSpread: 0.18,
    keyColor: 0xfff0d6, fillColor: 0xeef3ff,
    keyPos: [2.8, 4.8, 2.2]
  },
  FLOATING_STUDIO: {
    yaw: -10, pitch: 30, zoom: 1.0, lift: 0.045,
    rotation: [-0.045, 0, 0],
    background: 'radial-gradient(circle at 50% 38%, #fff1e7 0%, #f5dfd1 65%, #e9cdbb 100%)',
    ambient: 0.96, hemisphere: 0.76, key: 2.25, fill: 0.62, rim: 1.55,
    exposure: 1.08, shadow: 0.26, table: false, showDeskProps: false,
    showSunlitFloor: false, showHands: false, fanSpread: 0.0,
    keyColor: 0xfff4e9, fillColor: 0xf1f5ff,
    keyPos: [2.3, 4.4, 4.1]
  },
  HANDHELD_READING: {
    yaw: -13, pitch: 43, zoom: 1.13, lift: 0.015,
    rotation: [-0.025, 0, 0.012],
    background: 'radial-gradient(circle at 48% 34%, #f4f3ed 0%, #e4e4df 65%, #cfcfc9 100%)',
    ambient: 1.08, hemisphere: 0.90, key: 2.0, fill: 0.86, rim: 1.0,
    exposure: 1.12, shadow: 0.20, table: false, showDeskProps: false,
    showSunlitFloor: false, showHands: false, fanSpread: 0.0,
    keyColor: 0xfff9ee, fillColor: 0xe5efff,
    keyPos: [2.3, 4.4, 4.1]
  },
  WARM_DESK: {
    yaw: -24, pitch: 27, zoom: 0.86, lift: -0.085,
    rotation: [-0.115, 0, -0.012],
    background: 'linear-gradient(145deg, #4a3024 0%, #79543c 52%, #3b291f 100%)',
    ambient: 0.82, hemisphere: 0.62, key: 2.35, fill: 0.42, rim: 1.25,
    exposure: 1.02, shadow: 0.32, table: true, showDeskProps: false,
    showSunlitFloor: false, showHands: false, fanSpread: 0.0,
    keyColor: 0xffd39b, fillColor: 0xffe7cf,
    keyPos: [2.3, 4.4, 4.1]
  }
};

function applyViewPreset(name) {
  const preset = viewPresets[name] || viewPresets.FLOATING_STUDIO;
  viewPresetLiftY = preset.lift;
  currentFanSpread = preset.fanSpread || 0.0;
  activeShowHands = Boolean(preset.showHands);
  bookStageGroup.rotation.set(...preset.rotation);
  bookStageGroup.position.y = viewPresetLiftY;
  deskSurface.visible = Boolean(preset.table);
  deskSunOverlay.visible = Boolean(preset.showDeskProps);
  deskPropsGroup.visible = Boolean(preset.showDeskProps);
  sunlitFloor.visible = Boolean(preset.showSunlitFloor);
  deskRing.visible = false;
  shadowPlaneMat.opacity = preset.shadow;
  ambientLight.intensity = preset.ambient;
  hemiLight.intensity = preset.hemisphere;
  keyLight.intensity = preset.key;
  keyLight.color.setHex(preset.keyColor);
  if (preset.keyPos) {
    keyLight.position.set(...preset.keyPos);
  }
  fillLight.intensity = preset.fill;
  fillLight.color.setHex(preset.fillColor);
  rimLight.intensity = preset.rim;
  renderer.toneMappingExposure = preset.exposure;
  document.documentElement.style.background = preset.background;
  document.body.style.background = preset.background;
  const baseDist = getBaseCameraDistance();
  applyCameraSpherical(preset.yaw, preset.pitch, baseDist / preset.zoom);
  controls.minDistance = Math.max(1.9, baseDist * 0.42);
  controls.maxDistance = Math.max(8.5, baseDist * 1.85);
  controls.update();
}

let spineMesh = null;
applyViewPreset('FLOATING_STUDIO');

// Texture cache & loader
const textureLoader = new THREE.TextureLoader();
textureLoader.setCrossOrigin('anonymous');

function createFallbackTexture(label, bgHex = '#FAF5EC', textHex = '#2B1D16') {
  const c = document.createElement('canvas');
  c.width = 512;
  c.height = 684;
  const ctx = c.getContext('2d');
  ctx.fillStyle = bgHex;
  ctx.fillRect(0, 0, c.width, c.height);
  ctx.fillStyle = textHex;
  ctx.font = 'bold 28px serif';
  ctx.textAlign = 'center';
  ctx.fillText(label, c.width / 2, c.height / 2);
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

const SHARED_PAPER_TEX = createFallbackTexture('', '#FAF5EC');
const SHARED_COVER_TEX = createFallbackTexture('Memory Book', '#D8CFC2');

function loadPageTexture(url, fallbackLabel, fallbackBg) {
  if (!url) {
    return fallbackLabel ? createFallbackTexture(fallbackLabel, fallbackBg) : SHARED_PAPER_TEX;
  }
  const maxAniso = Math.min(8, renderer.capabilities.getMaxAnisotropy());
  const tex = textureLoader.load(
    url,
    (loaded) => {
      loaded.colorSpace = THREE.SRGBColorSpace;
      loaded.generateMipmaps = true;
      loaded.minFilter = THREE.LinearMipmapLinearFilter;
      loaded.magFilter = THREE.LinearFilter;
      loaded.anisotropy = maxAniso;
      loaded.needsUpdate = true;
    },
    undefined,
    () => {
      // Retain silently on error
    }
  );
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = maxAniso;
  return tex;
}

// Build rigged SkinnedMesh geometry with exact monotonic skin weights (no fore-edge wrapping)
function buildRiggedSheetGeometry(width, height, depth, segments, heightSegments) {
  const segmentWidth = width / segments;
  const geometry = new THREE.BoxGeometry(width, height, depth, segments, heightSegments, 1);
  // Shift spine hinge origin to x = 0
  geometry.translate(width / 2, 0, 0);

  const posAttr = geometry.attributes.position;
  const vertex = new THREE.Vector3();
  const skinIndexes = [];
  const skinWeights = [];

  for (let i = 0; i < posAttr.count; i++) {
    vertex.fromBufferAttribute(posAttr, i);
    const x = Math.max(0, vertex.x);
    const floatIdx = THREE.MathUtils.clamp(x / segmentWidth, 0, segments);
    let skinIdx = Math.floor(floatIdx);
    let weightNext = floatIdx - skinIdx;
    if (skinIdx >= segments) {
      skinIdx = segments - 1;
      weightNext = 1.0;
    }
    const nextIdx = skinIdx + 1;
    const weightCurr = 1.0 - weightNext;

    skinIndexes.push(skinIdx, nextIdx, 0, 0);
    skinWeights.push(weightCurr, weightNext, 0, 0);
  }

  geometry.setAttribute('skinIndex', new THREE.Uint16BufferAttribute(skinIndexes, 4));
  geometry.setAttribute('skinWeight', new THREE.Float32BufferAttribute(skinWeights, 4));
  return { geometry, segmentWidth };
}

// Precompute smooth C2 open-book archival paper arch slope profile (Z >= 0 everywhere, flat fore-edge)
function buildArchSlopeProfile(segments, segmentWidth) {
  const MAX_ARCH_HEIGHT = 0.115;
  const heights = [];
  for (let i = 0; i <= segments; i++) {
    const u = i / segments;
    // Exact C2 pillow arch: max = 1.0 at u = 1/3, zero slope & zero height at u = 1.0
    const h = MAX_ARCH_HEIGHT * 6.75 * u * (1 - u) * (1 - u);
    heights.push(h);
  }
  const slopes = [0];
  for (let i = 1; i <= segments; i++) {
    const dz = heights[i] - heights[i - 1];
    slopes.push(Math.atan2(dz, segmentWidth));
  }
  return slopes;
}

const PAPER_ARCH_SLOPES = buildArchSlopeProfile(
  PAGE_SEGMENTS,
  PAGE_WIDTH / PAGE_SEGMENTS
);

class BookSheet {
  constructor({
    index,
    totalSheets,
    frontUrl,
    backUrl,
    frontPageIndex,
    backPageIndex,
    coverColorHex,
    isFrontCover,
    isBackCover,
    title,
  }) {
    this.index = index;
    this.totalSheets = totalSheets;
    this.frontUrl = frontUrl;
    this.backUrl = backUrl;
    this.frontPageIndex = frontPageIndex != null ? frontPageIndex : -1;
    this.backPageIndex = backPageIndex != null ? backPageIndex : -1;
    this.coverColorHex = coverColorHex;
    this.title = title;
    this.isCover = isFrontCover || isBackCover;
    this.isFrontCover = isFrontCover;
    this.isBackCover = isBackCover;
    this.progress = 0; // 0 = right stack, 1 = left stack
    this.prevTargetOpened = 0;
    this.flipDirection = 1;
    this.texturesActive = false;
    this.bonesSettled = false;

    const width = this.isCover ? COVER_WIDTH : PAGE_WIDTH;
    const height = this.isCover ? COVER_HEIGHT : PAGE_HEIGHT;
    const depth = this.isCover ? COVER_DEPTH : PAGE_DEPTH;
    const segments = this.isCover ? 4 : PAGE_SEGMENTS;
    const heightSegments = this.isCover ? 2 : PAGE_HEIGHT_SEGMENTS;

    const { geometry, segmentWidth } = buildRiggedSheetGeometry(
      width,
      height,
      depth,
      segments,
      heightSegments
    );
    this.segmentWidth = segmentWidth;
    this.segments = segments;

    const edgeColor = this.isCover
      ? new THREE.Color(coverColorHex || '#D8CFC2').multiplyScalar(0.92)
      : new THREE.Color('#EFE8DC');

    const frontTex = this.isCover
      ? loadPageTexture(frontUrl, title || 'Memory Book', coverColorHex || '#FAF5EC')
      : SHARED_PAPER_TEX;
    const backTex = this.isCover
      ? loadPageTexture(backUrl, 'Memory', '#FAF5EC')
      : SHARED_PAPER_TEX;
    this.texturesActive = this.isCover;

    const edgeMat = new THREE.MeshStandardMaterial({
      color: edgeColor,
      roughness: this.isCover ? 0.62 : 0.86,
      metalness: 0.02,
    });

    const frontMat = this.isCover
      ? new THREE.MeshStandardMaterial({
          map: frontTex,
          roughness: 0.54,
          metalness: 0.03,
        })
      : new THREE.MeshPhysicalMaterial({
          map: frontTex,
          roughness: 0.24,
          metalness: 0.02,
          clearcoat: 0.42,
          clearcoatRoughness: 0.18,
          reflectivity: 0.45,
        });

    const backMat = this.isCover
      ? new THREE.MeshStandardMaterial({
          map: backTex,
          roughness: 0.54,
          metalness: 0.03,
        })
      : new THREE.MeshPhysicalMaterial({
          map: backTex,
          roughness: 0.24,
          metalness: 0.02,
          clearcoat: 0.42,
          clearcoatRoughness: 0.18,
          reflectivity: 0.45,
        });

    // BoxGeometry material faces: [+X, -X, +Y, -Y, +Z (front), -Z (back)]
    this.materials = [edgeMat, edgeMat, edgeMat, edgeMat, frontMat, backMat];

    const bones = [];
    for (let i = 0; i <= segments; i++) {
      const bone = new THREE.Bone();
      bones.push(bone);
      if (i === 0) {
        bone.position.x = 0;
      } else {
        bone.position.x = segmentWidth;
        bones[i - 1].add(bone);
      }
    }

    this.bones = bones;
    this.skeleton = new THREE.Skeleton(bones);

    this.mesh = new THREE.SkinnedMesh(geometry, this.materials);
    this.mesh.castShadow = true;
    this.mesh.receiveShadow = true;
    this.mesh.frustumCulled = false;
    this.mesh.add(bones[0]);
    this.mesh.bind(this.skeleton);
    this.mesh.userData = { sheetIndex: index };

    // Nested hierarchy: pivotGroup controls WORLD spine (X, Z) outside Y hinge rotation
    this.hingeGroup = new THREE.Group();
    this.hingeGroup.add(this.mesh);

    this.pivotGroup = new THREE.Group();
    this.pivotGroup.add(this.hingeGroup);
  }

  ensureTexturesLoaded() {
    if (this.isCover || this.texturesActive) return;
    this.materials[4].map = loadPageTexture(this.frontUrl, '', '#FAF5EC');
    this.materials[4].needsUpdate = true;
    this.materials[5].map = loadPageTexture(this.backUrl, '', '#FAF5EC');
    this.materials[5].needsUpdate = true;
    this.texturesActive = true;
  }

  releaseTextures() {
    if (this.isCover || !this.texturesActive) return;
    const fm = this.materials[4];
    const bm = this.materials[5];
    if (fm.map && fm.map !== SHARED_PAPER_TEX && fm.map !== SHARED_COVER_TEX) {
      fm.map.dispose();
    }
    if (bm.map && bm.map !== SHARED_PAPER_TEX && bm.map !== SHARED_COVER_TEX) {
      bm.map.dispose();
    }
    fm.map = SHARED_PAPER_TEX;
    fm.needsUpdate = true;
    bm.map = SHARED_PAPER_TEX;
    bm.needsUpdate = true;
    this.texturesActive = false;
  }

  snapToState(opened) {
    this.progress = opened ? 1 : 0;
    this.prevTargetOpened = this.progress;
    this.bonesSettled = false;
  }

  update(delta, delayedPage, activeDrag) {
    const isOpened = delayedPage > this.index ? 1 : 0;
    if (isOpened !== this.prevTargetOpened) {
      this.flipDirection = isOpened > this.prevTargetOpened ? 1 : -1;
      this.prevTargetOpened = isOpened;
    }

    let targetProgress = isOpened;
    let speed = 5.6;

    if (activeDrag && activeDrag.sheetIndex === this.index) {
      targetProgress = THREE.MathUtils.clamp(activeDrag.progress, 0.015, 0.985);
      speed = 18.0;
    }

    const t = 1 - Math.exp(-speed * delta);
    this.progress += (targetProgress - this.progress) * t;

    const p = this.progress; // 0 = right stack, 1 = left stack
    const N = this.totalSheets;
    const innerCount = Math.max(1, N - 2);
    const isBookOpen = delayedPage > 0 && delayedPage < N;
    const midTurn = Math.sin(p * Math.PI);

    // 1. World-space Z stacking height (strictly monotonic: top visible sheet ALWAYS highest Z)
    let rightZ = 0;
    let leftZ = 0;

    if (this.isFrontCover) {
      rightZ = COVER_CLEARANCE + innerCount * activeSlotStep + COVER_CLEARANCE * 0.75;
      leftZ = 0;
    } else if (this.isBackCover) {
      rightZ = 0;
      leftZ = COVER_CLEARANCE + innerCount * activeSlotStep + COVER_CLEARANCE * 0.75;
    } else {
      // Inner sheets: index 1..(N-2)
      // Right stack: index 1 is top, index N-2 is directly above back cover
      const rightSlot = Math.max(0, (N - 2) - this.index);
      rightZ = COVER_CLEARANCE + rightSlot * activeSlotStep;
      // Left stack: index 1 is directly above front cover, index N-2 is top
      const leftSlot = Math.max(0, this.index - 1);
      leftZ = COVER_CLEARANCE + leftSlot * activeSlotStep;
    }

    const maxStackZ = COVER_CLEARANCE + innerCount * activeSlotStep;
    // Lift turning sheet cleanly ABOVE both stacks in WORLD +Z throughout entire 0..1 sweep
    const arcLiftZ = midTurn * (maxStackZ * 0.55 + 0.095);
    this.pivotGroup.position.z = THREE.MathUtils.lerp(rightZ, leftZ, p) + arcLiftZ;

    // 2. Spine gutter horizontal spacing (separates left/right boards cleanly without gap or piercing)
    let rightX = 0;
    let leftX = 0;
    if (!isBookOpen) {
      rightX = 0;
      leftX = 0;
    } else if (this.isFrontCover) {
      rightX = 0.024;
      leftX = -0.028;
    } else if (this.isBackCover) {
      rightX = 0.028;
      leftX = -0.024;
    } else {
      const ratio = (this.index - 1) / Math.max(1, innerCount - 1);
      rightX = 0.010 + (1 - ratio) * 0.006;
      leftX = -0.010 - ratio * 0.006;
    }
    this.pivotGroup.position.x = THREE.MathUtils.lerp(rightX, leftX, p);

    // 3. Base hinge rotation (Right ~ 0 -> Left ~ -PI; outer covers rest flattest on desk)
    let restRightAngle = 0;
    let restLeftAngle = -Math.PI;
    const distFromActive = isOpened
      ? Math.max(0, (delayedPage - 1) - this.index)
      : Math.max(0, this.index - delayedPage);

    let fanBoostArch = 0;
    if (isBookOpen) {
      if (this.isCover) {
        restRightAngle = -0.014;
        restLeftAngle = -Math.PI + 0.014;
      } else {
        const rightOrder = Math.max(0, (N - 2) - this.index);
        const leftOrder = Math.max(0, this.index - 1);
        const fanTier = currentFanSpread > 0.01 && distFromActive <= 3
          ? ((4 - distFromActive) / 4) * currentFanSpread * (1 - midTurn)
          : 0;
        const fanAngle = fanTier * 0.24;
        fanBoostArch = fanTier * 0.34;
        restRightAngle = -0.024 - rightOrder * 0.0028 - fanAngle;
        restLeftAngle = -Math.PI + 0.024 + leftOrder * 0.0028 + fanAngle;
      }
    }
    this.hingeGroup.rotation.y = THREE.MathUtils.lerp(restRightAngle, restLeftAngle, p);

    // 4. Skeletal bone bending (rigid covers, smoothly arched & curling glossy inner sheets)
    const bones = this.bones;
    const nBones = bones.length;

    if (this.isCover) {
      for (let i = 0; i < nBones; i++) {
        bones[i].rotation.y = 0;
        bones[i].rotation.x = 0;
      }
      return;
    }

    // Sliding-window optimization: buried resting sheets far from the active spread skip redundant bone passes
    const isDraggingThis = activeDrag && activeDrag.sheetIndex === this.index;
    const isNearActive = distFromActive <= 8 || Math.abs(this.progress - isOpened) >= 0.002 || isDraggingThis;
    if (!isNearActive && this.bonesSettled) {
      return;
    }
    this.bonesSettled = !isNearActive;

    // Surface proximity ensures top visible sheets have fuller pillow arch than buried sheets below
    const stackArchScale = isBookOpen
      ? THREE.MathUtils.lerp(1.0, 0.42, Math.min(1, distFromActive / Math.max(1, innerCount)))
      : 0;
    const archAmp = (stackArchScale + fanBoostArch) * (1 - midTurn * 0.78);

    const restSign = THREE.MathUtils.lerp(-1, 1, p);

    const dragDir = isDraggingThis
      ? (activeDrag.deltaX < 0 ? 1 : -1)
      : this.flipDirection;

    let prevTotalYaw = 0;
    for (let i = 1; i < nBones; i++) {
      const u = i / (nBones - 1);
      const restAngleAtI = restSign * PAPER_ARCH_SLOPES[i] * archAmp;
      const curlAngleAtI = dragDir * midTurn * 0.36 * Math.sin(u * Math.PI * 0.72);
      const desiredTotalYaw = restAngleAtI + curlAngleAtI;
      bones[i].rotation.y = desiredTotalYaw - prevTotalYaw;
      prevTotalYaw = desiredTotalYaw;
      bones[i].rotation.x = dragDir * midTurn * 0.0085 * Math.sin(u * Math.PI);
    }
  }

  dispose() {
    this.mesh.geometry.dispose();
    this.materials.forEach((m) => {
      if (m.map && m.map !== SHARED_PAPER_TEX && m.map !== SHARED_COVER_TEX) {
        m.map.dispose();
      }
      m.dispose();
    });
  }
}

// Engine state
let albumState = null;
let sheets = [];
let totalAlbumSpreads = 1;
let targetPage = 2; // 0 = closed cover, 1 = front flyleaf, 2.. = Spread 0..
let delayedPage = 2;
let isOrbitMode = false;
let lastNotifiedSpread = -1;
let lastPageStepTime = performance.now();

// Interactive pointer gesture tracking
const raycaster = new THREE.Raycaster();
const pointerNDC = new THREE.Vector2();
let activePointer = null;
let activeDrag = null;
let longPressTimer = null;

function syncSheetTextures(centerPage) {
  for (let i = 0; i < sheets.length; i++) {
    const s = sheets[i];
    if (s.isCover) continue;
    const dist = Math.abs(s.index - centerPage);
    if (dist <= 3) {
      s.ensureTexturesLoaded();
    } else if (dist > 7 && s.texturesActive) {
      s.releaseTextures();
    }
  }
}

function setControlsOrbit(enabled) {
  isOrbitMode = Boolean(enabled);
  if (isOrbitMode) {
    controls.touches = {
      ONE: THREE.TOUCH.ROTATE,
      TWO: THREE.TOUCH.DOLLY_ROTATE,
    };
    controls.enableRotate = true;
  } else {
    controls.touches = {
      ONE: null,
      TWO: THREE.TOUCH.DOLLY_ROTATE,
    };
    controls.enableRotate = true;
  }
}
setControlsOrbit(false);

function clearBookMeshes() {
  sheets.forEach((s) => {
    bookPivotGroup.remove(s.pivotGroup);
    s.dispose();
  });
  sheets = [];
  if (spineMesh) {
    bookPivotGroup.remove(spineMesh);
    spineMesh.geometry.dispose();
    spineMesh.material.dispose();
    spineMesh = null;
  }
}

function buildBookFromAlbum(album) {
  clearBookMeshes();
  albumState = album;

  const totalPages = album.pages ? album.pages.length : 0;
  totalAlbumSpreads = Math.max(1, Math.ceil(totalPages / 2));

  const endpaper = album.endpaperUrl || album.backCoverUrl;
  const sheetSpecs = [];

  // Sheet 0: Front Hardcover Board (oversized rim framing inner paper block)
  sheetSpecs.push({
    frontUrl: album.coverUrl,
    backUrl: endpaper,
    frontPageIndex: -1,
    backPageIndex: -1,
    isFrontCover: true,
    isBackCover: false,
  });

  // Sheet 1: Front Flyleaf / First Spread Left Page (ensures Spread 0 Left is thin curved photo paper!)
  sheetSpecs.push({
    frontUrl: endpaper,
    backUrl: totalPages > 0 ? album.pages[0].url : endpaper,
    frontPageIndex: -1,
    backPageIndex: totalPages > 0 ? 0 : -1,
    isFrontCover: false,
    isBackCover: false,
  });

  // Spread sheets pairing [pages[2s+1] (front/Right) | pages[2s+2] (back/Left)]
  for (let s = 0; s < totalAlbumSpreads; s++) {
    const rightIdx = 2 * s + 1;
    const nextLeftIdx = 2 * s + 2;
    const frontUrl = rightIdx < totalPages ? album.pages[rightIdx].url : endpaper;
    const backUrl = nextLeftIdx < totalPages ? album.pages[nextLeftIdx].url : endpaper;
    sheetSpecs.push({
      frontUrl,
      backUrl,
      frontPageIndex: rightIdx < totalPages ? rightIdx : -1,
      backPageIndex: nextLeftIdx < totalPages ? nextLeftIdx : -1,
      isFrontCover: false,
      isBackCover: false,
    });
  }

  // Sheet Last: Back Hardcover Board (oversized rim framing right inner paper block)
  sheetSpecs.push({
    frontUrl: endpaper,
    backUrl: album.backCoverUrl,
    frontPageIndex: -1,
    backPageIndex: -1,
    isFrontCover: false,
    isBackCover: true,
  });

  const innerCount = Math.max(1, sheetSpecs.length - 2);
  activeSlotStep = Math.min(BASE_SHEET_SLOT_STEP, 0.18 / innerCount);

  // Clean recessed cloth/leather spine strip tucked behind cover hinges (never pierces open gutter)
  const spineGeo = new THREE.BoxGeometry(0.068, COVER_HEIGHT, 0.016, 4, 2, 1);
  const spineMat = new THREE.MeshStandardMaterial({
    color: new THREE.Color(album.spineHex || '#8C6D4F'),
    roughness: 0.58,
    metalness: 0.03,
  });
  spineMesh = new THREE.Mesh(spineGeo, spineMat);
  spineMesh.castShadow = true;
  spineMesh.receiveShadow = true;
  spineMesh.position.set(0, 0, -0.012);
  bookPivotGroup.add(spineMesh);

  sheetSpecs.forEach((spec, i) => {
    const sheet = new BookSheet({
      index: i,
      totalSheets: sheetSpecs.length,
      frontUrl: spec.frontUrl,
      backUrl: spec.backUrl,
      frontPageIndex: spec.frontPageIndex,
      backPageIndex: spec.backPageIndex,
      coverColorHex: album.coverHex,
      isFrontCover: spec.isFrontCover,
      isBackCover: spec.isBackCover,
      title: album.title,
    });
    bookPivotGroup.add(sheet.pivotGroup);
    sheets.push(sheet);
  });

  const desiredSpread = album.initialSpread != null ? album.initialSpread : 0;
  const clampedSpread = THREE.MathUtils.clamp(desiredSpread, 0, totalAlbumSpreads - 1);
  // Spread s corresponds to targetPage = s + 2 (so Sheet 0 + Sheet 1 sit left, Sheet 2+ sit right)
  targetPage = THREE.MathUtils.clamp(clampedSpread + 2, 2, Math.max(2, sheets.length - 1));
  delayedPage = targetPage;

  sheets.forEach((sheet, i) => {
    sheet.snapToState(delayedPage > i);
  });
  syncSheetTextures(targetPage);

  if (loadingBadge) {
    loadingBadge.classList.add('hidden');
  }
  notifySpreadChanged();
}

function notifySpreadChanged() {
  const currentSpread = THREE.MathUtils.clamp(targetPage - 2, 0, totalAlbumSpreads - 1);
  if (currentSpread !== lastNotifiedSpread) {
    lastNotifiedSpread = currentSpread;
    if (window.AndroidBookBridge && window.AndroidBookBridge.onSpreadChanged) {
      window.AndroidBookBridge.onSpreadChanged(currentSpread);
    }
  }
}

function goToPage(nextPage, playSound = true) {
  const maxPage = Math.max(1, sheets.length);
  const clamped = THREE.MathUtils.clamp(Math.round(nextPage), 0, maxPage);
  if (clamped !== targetPage) {
    targetPage = clamped;
    syncSheetTextures(targetPage);
    if (playSound && window.AndroidBookBridge && window.AndroidBookBridge.onPlayFlipSound) {
      window.AndroidBookBridge.onPlayFlipSound();
    }
    notifySpreadChanged();
  }
}

function clearLongPressTimer() {
  if (longPressTimer) {
    clearTimeout(longPressTimer);
    longPressTimer = null;
  }
}

// Pointer / Touch Gesture Handling for Physical Page Curl, Tap Flip & Long-Press Photo View
renderer.domElement.addEventListener('pointerdown', (e) => {
  clearLongPressTimer();
  if (isOrbitMode || !e.isPrimary) {
    activePointer = null;
    activeDrag = null;
    return;
  }

  const rect = renderer.domElement.getBoundingClientRect();
  pointerNDC.x = ((e.clientX - rect.left) / rect.width) * 2 - 1;
  pointerNDC.y = -((e.clientY - rect.top) / rect.height) * 2 + 1;

  raycaster.setFromCamera(pointerNDC, camera);
  const hits = raycaster.intersectObjects(
    sheets.map((s) => s.mesh),
    false
  );

  if (hits.length > 0) {
    const firstHit = hits[0];
    const hitSheetIdx = firstHit.object.userData.sheetIndex;
    const hitSheet = sheets[hitSheetIdx];
    const matIdx = firstHit.face ? firstHit.face.materialIndex : -1;
    const hitPageIndex = hitSheet
      ? (matIdx === 4 ? hitSheet.frontPageIndex : (matIdx === 5 ? hitSheet.backPageIndex : -1))
      : -1;
    const hitUv = firstHit.uv ? { x: firstHit.uv.x, y: firstHit.uv.y } : null;

    const localHit = bookPivotGroup.worldToLocal(firstHit.point.clone());
    const isRightPage = hitSheetIdx >= targetPage || (targetPage === 0) || (localHit.x >= 0 && targetPage < sheets.length);

    let sheetToCurl;
    if (isRightPage) {
      sheetToCurl = Math.min(targetPage, sheets.length - 1);
    } else {
      sheetToCurl = Math.max(targetPage - 1, 0);
    }

    activePointer = {
      pointerId: e.pointerId,
      startX: e.clientX,
      startY: e.clientY,
      isRightSide: isRightPage,
      hitSheetIndex: hitSheetIdx,
      hitPageIndex,
      hitUv,
      curlSheetIndex: sheetToCurl,
      startedOpened: !isRightPage,
      moved: false,
      longPressTriggered: false,
    };

    if (hitPageIndex >= 0 && hitUv) {
      longPressTimer = setTimeout(() => {
        if (
          activePointer &&
          !activePointer.moved &&
          !activeDrag &&
          !isOrbitMode &&
          activePointer.hitPageIndex >= 0 &&
          activePointer.hitUv
        ) {
          activePointer.longPressTriggered = true;
          const normX = THREE.MathUtils.clamp(activePointer.hitUv.x, 0, 1);
          const normY = THREE.MathUtils.clamp(1.0 - activePointer.hitUv.y, 0, 1);
          if (window.AndroidBookBridge && window.AndroidBookBridge.onPageLongPressed) {
            window.AndroidBookBridge.onPageLongPressed(activePointer.hitPageIndex, normX, normY);
          }
        }
      }, 450);
    }
  } else {
    activePointer = null;
  }
});

renderer.domElement.addEventListener('pointermove', (e) => {
  if (!activePointer || e.pointerId !== activePointer.pointerId || isOrbitMode) {
    return;
  }

  const dx = e.clientX - activePointer.startX;
  const dy = e.clientY - activePointer.startY;
  if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
    activePointer.moved = true;
    clearLongPressTimer();
  }

  if (activePointer.curlSheetIndex >= 0 && Math.abs(dx) > 10 && !activePointer.longPressTriggered) {
    const span = Math.max(window.innerWidth * 0.45, 130);
    const rawProgress = activePointer.startedOpened
      ? 1 - Math.max(0, dx) / span
      : Math.max(0, -dx) / span;

    activeDrag = {
      sheetIndex: activePointer.curlSheetIndex,
      progress: THREE.MathUtils.clamp(rawProgress, 0.015, 0.985),
      deltaX: dx,
    };
  }
});

function handlePointerEnd(e) {
  clearLongPressTimer();
  if (!activePointer || e.pointerId !== activePointer.pointerId) return;

  if (activePointer.longPressTriggered) {
    activeDrag = null;
    activePointer = null;
    return;
  }

  const dx = e.clientX - activePointer.startX;
  const maxPhotoPage = totalAlbumSpreads + 1;
  if (activeDrag) {
    if (!activePointer.startedOpened && dx < -44 && targetPage < maxPhotoPage) {
      goToPage(targetPage < 2 ? 2 : targetPage + 1, true);
    } else if (activePointer.startedOpened && dx > 44) {
      goToPage(targetPage <= 2 ? 0 : targetPage - 1, true);
    }
    activeDrag = null;
  } else if (!activePointer.moved && activePointer.hitSheetIndex >= 0) {
    if (activePointer.isRightSide && targetPage < maxPhotoPage) {
      goToPage(targetPage < 2 ? 2 : targetPage + 1, true);
    } else if (!activePointer.isRightSide) {
      goToPage(targetPage <= 2 ? 0 : targetPage - 1, true);
    }
  }
  activePointer = null;
}

renderer.domElement.addEventListener('pointerup', handlePointerEnd);
renderer.domElement.addEventListener('pointercancel', () => {
  clearLongPressTimer();
  activePointer = null;
  activeDrag = null;
});

// Resize handling
window.addEventListener('resize', () => {
  renderer.setSize(window.innerWidth, window.innerHeight);
  updateResponsiveFraming(false);
});

// Smooth render loop
const clock = new THREE.Clock();

function animate() {
  requestAnimationFrame(animate);
  const delta = Math.min(clock.getDelta(), 0.05);
  const elapsed = clock.elapsedTime;

  if (Math.abs(delayedPage - targetPage) > 0.01) {
    const now = performance.now();
    const gap = Math.abs(targetPage - delayedPage);
    const timeout = gap > 2 ? 70 : 120;
    if (now - lastPageStepTime > timeout) {
      lastPageStepTime = now;
      if (targetPage > delayedPage) {
        delayedPage = Math.min(targetPage, delayedPage + 1);
      } else {
        delayedPage = Math.max(targetPage, delayedPage - 1);
      }
      syncSheetTextures(delayedPage);
    }
  }

  // Grounded gentle studio presentation breathing + automatic spine centering (closed vs open)
  const floatAmp = (deskSurface.visible || sunlitFloor.visible) ? 0.002 : 0.009;
  bookStageGroup.position.y = viewPresetLiftY + Math.sin(elapsed * 1.0) * floatAmp;
  const isBookCurrentlyOpen = delayedPage > 0 && delayedPage < sheets.length;
  handsGroup.visible = activeShowHands && isBookCurrentlyOpen;
  const centerShiftX =
    delayedPage === 0
      ? -COVER_WIDTH * 0.5
      : delayedPage >= sheets.length
        ? COVER_WIDTH * 0.5
        : 0;
  bookPivotGroup.position.x += (centerShiftX - bookPivotGroup.position.x) * 0.12;

  // Adjust spine bridge cleanly when open vs closed
  if (spineMesh) {
    const isBookOpen = delayedPage > 0 && delayedPage < sheets.length;
    const targetSpineScaleX = isBookOpen ? 1.0 : 0.45;
    const targetSpineX = isBookOpen ? 0 : (delayedPage === 0 ? -0.012 : 0.012);
    const targetSpineZ = isBookOpen ? -0.014 : 0.025;
    spineMesh.scale.x += (targetSpineScaleX - spineMesh.scale.x) * 0.15;
    spineMesh.position.x += (targetSpineX - spineMesh.position.x) * 0.15;
    spineMesh.position.z += (targetSpineZ - spineMesh.position.z) * 0.15;
  }

  for (let i = 0; i < sheets.length; i++) {
    sheets[i].update(delta, delayedPage, activeDrag);
  }

  controls.update();
  renderer.render(scene, camera);

  if (window.AndroidBookBridge && window.AndroidBookBridge.onCameraAngle) {
    const offset = camera.position.clone().sub(controls.target);
    const sph = new THREE.Spherical().setFromVector3(offset);
    const yawDeg = Math.round(THREE.MathUtils.radToDeg(sph.theta));
    const pitchDeg = Math.round(THREE.MathUtils.radToDeg(Math.PI / 2 - sph.phi));
    if (animate._lastYaw !== yawDeg || animate._lastPitch !== pitchDeg) {
      animate._lastYaw = yawDeg;
      animate._lastPitch = pitchDeg;
      window.AndroidBookBridge.onCameraAngle(yawDeg, pitchDeg);
    }
  }
}
animate();

// Public API called by Kotlin WebView bridge
window.MemoryBook3D = {
  loadAlbum(albumJson) {
    const album = typeof albumJson === 'string' ? JSON.parse(albumJson) : albumJson;
    buildBookFromAlbum(album);
  },
  turnNext() {
    const maxPhotoPage = totalAlbumSpreads + 1;
    if (targetPage < maxPhotoPage) {
      goToPage(targetPage < 2 ? 2 : targetPage + 1, true);
    }
  },
  turnPrevious() {
    goToPage(targetPage <= 2 ? 0 : targetPage - 1, true);
  },
  goToSpread(spreadIndex) {
    const clampedSpread = THREE.MathUtils.clamp(spreadIndex, 0, totalAlbumSpreads - 1);
    goToPage(clampedSpread + 2, false);
  },
  closeCover() {
    goToPage(0, true);
  },
  setOrbitMode(enabled) {
    setControlsOrbit(enabled);
  },
  setCameraPreset(yawDeg, pitchDeg, zoom = 1.0) {
    const baseDist = getBaseCameraDistance();
    const clampedZoom = THREE.MathUtils.clamp(zoom || 1.0, 0.55, 2.2);
    applyCameraSpherical(yawDeg, pitchDeg, baseDist / clampedZoom);
  },
  setViewPreset(name) {
    if (Object.prototype.hasOwnProperty.call(viewPresets, name)) {
      applyViewPreset(name);
    }
  },
  adjustZoom(factor) {
    const offset = camera.position.clone().sub(controls.target);
    const newLen = THREE.MathUtils.clamp(
      offset.length() / factor,
      controls.minDistance,
      controls.maxDistance
    );
    offset.setLength(newLen);
    camera.position.copy(controls.target).add(offset);
    controls.update();
  },
};

if (window.AndroidBookBridge && window.AndroidBookBridge.onEngineReady) {
  window.AndroidBookBridge.onEngineReady();
}
