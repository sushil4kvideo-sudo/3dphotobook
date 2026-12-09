import * as THREE from './vendor/three.module.min.js';
import { OrbitControls } from './vendor/OrbitControls.js';

/**
 * Three.js SkinnedMesh 3D Photo Album Engine
 * Preserves authentic skeletal bone-chain page bending, glossy PBR paper materials,
 * hardcover boards, soft studio shadows, OrbitControls 3D space rotation, and interactive
 * drag/tap page curling bridged to native Android.
 */

const PAGE_WIDTH = 1.28;
const PAGE_HEIGHT = 1.71;
const PAGE_DEPTH = 0.0045;
const COVER_WIDTH = 1.33;
const COVER_HEIGHT = 1.78;
const COVER_DEPTH = 0.022;
const PAGE_SEGMENTS = 32;

const EASING_FACTOR = 0.55;
const EASING_FACTOR_FOLD = 0.35;
const INSIDE_CURVE_STRENGTH = 0.175;
const OUTSIDE_CURVE_STRENGTH = 0.032;
const TURNING_CURVE_STRENGTH = 0.095;

const container = document.getElementById('canvas-container');
const loadingBadge = document.getElementById('loading-badge');

const scene = new THREE.Scene();

const camera = new THREE.PerspectiveCamera(
  42,
  window.innerWidth / Math.max(window.innerHeight, 1),
  0.05,
  80
);
camera.position.set(0, 1.45, 3.85);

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
renderer.toneMappingExposure = 1.08;
renderer.outputColorSpace = THREE.SRGBColorSpace;
container.appendChild(renderer.domElement);

// Studio Lighting for glossy paper highlights & natural shadow depth
const ambientLight = new THREE.AmbientLight(0xfff4ea, 0.95);
scene.add(ambientLight);

const hemiLight = new THREE.HemisphereLight(0xfff9f3, 0xcab5a0, 0.75);
scene.add(hemiLight);

const keyLight = new THREE.DirectionalLight(0xfff6ed, 2.25);
keyLight.position.set(2.4, 5.2, 3.6);
keyLight.castShadow = true;
keyLight.shadow.mapSize.width = 2048;
keyLight.shadow.mapSize.height = 2048;
keyLight.shadow.camera.near = 1;
keyLight.shadow.camera.far = 16;
keyLight.shadow.camera.left = -3.4;
keyLight.shadow.camera.right = 3.4;
keyLight.shadow.camera.top = 3.4;
keyLight.shadow.camera.bottom = -3.4;
keyLight.shadow.bias = -0.0004;
keyLight.shadow.normalBias = 0.015;
scene.add(keyLight);

const fillLight = new THREE.DirectionalLight(0xeef5ff, 0.72);
fillLight.position.set(-3.2, 2.8, 2.2);
scene.add(fillLight);

const rimLight = new THREE.SpotLight(0xffe6cc, 1.8, 12, Math.PI / 4, 0.5, 1.2);
rimLight.position.set(0.2, 3.6, -2.8);
scene.add(rimLight);

// Soft studio floor shadow plane
const shadowPlaneGeo = new THREE.PlaneGeometry(36, 36);
shadowPlaneGeo.rotateX(-Math.PI / 2);
const shadowPlaneMat = new THREE.ShadowMaterial({
  color: 0x2b1b12,
  opacity: 0.22,
});
const shadowPlane = new THREE.Mesh(shadowPlaneGeo, shadowPlaneMat);
shadowPlane.position.y = -1.25;
shadowPlane.receiveShadow = true;
scene.add(shadowPlane);

// Subtle warm wooden desk halo beneath the book
const deskRingGeo = new THREE.CircleGeometry(2.6, 64);
deskRingGeo.rotateX(-Math.PI / 2);
const deskRingMat = new THREE.MeshStandardMaterial({
  color: 0xdcc7b1,
  roughness: 0.85,
  metalness: 0.0,
  transparent: true,
  opacity: 0.28,
});
const deskRing = new THREE.Mesh(deskRingGeo, deskRingMat);
deskRing.position.y = -1.255;
deskRing.receiveShadow = true;
scene.add(deskRing);

// OrbitControls for 3D camera rotation, tilt, and zoom
const controls = new OrbitControls(camera, renderer.domElement);
controls.enableDamping = true;
controls.dampingFactor = 0.065;
controls.enablePan = false;
controls.minDistance = 2.05;
controls.maxDistance = 6.8;
controls.minPolarAngle = 0.12;
controls.maxPolarAngle = Math.PI * 0.48;
controls.target.set(0, -0.04, 0);
controls.update();

// Root group for float + hover tilt
const bookStageGroup = new THREE.Group();
bookStageGroup.rotation.x = -0.08;
scene.add(bookStageGroup);

const bookPivotGroup = new THREE.Group();
bookStageGroup.add(bookPivotGroup);

// Spine bridge mesh for closed/open transition
let spineMesh = null;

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

function loadPageTexture(url, fallbackLabel, fallbackBg) {
  const fallback = createFallbackTexture(fallbackLabel, fallbackBg);
  if (!url) return fallback;
  const tex = textureLoader.load(
    url,
    (loaded) => {
      loaded.colorSpace = THREE.SRGBColorSpace;
      loaded.anisotropy = Math.min(8, renderer.capabilities.getMaxAnisotropy());
      loaded.needsUpdate = true;
    },
    undefined,
    () => {
      // Fallback stays visible if load fails
    }
  );
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

// Build rigged SkinnedMesh geometry for a page or cover
function buildRiggedSheetGeometry(width, height, depth, segments) {
  const segmentWidth = width / segments;
  const geometry = new THREE.BoxGeometry(width, height, depth, segments, 2, 1);
  // Shift origin from center to left spine edge (x = 0)
  geometry.translate(width / 2, 0, 0);

  const posAttr = geometry.attributes.position;
  const vertex = new THREE.Vector3();
  const skinIndexes = [];
  const skinWeights = [];

  for (let i = 0; i < posAttr.count; i++) {
    vertex.fromBufferAttribute(posAttr, i);
    const x = Math.max(0, vertex.x);
    const rawIdx = Math.floor(x / segmentWidth);
    const skinIdx = Math.min(rawIdx, segments - 1);
    const nextIdx = Math.min(skinIdx + 1, segments);
    const weightNext = Math.min(1, Math.max(0, (x % segmentWidth) / segmentWidth));
    const weightCurr = 1 - weightNext;

    skinIndexes.push(skinIdx, nextIdx, 0, 0);
    skinWeights.push(weightCurr, weightNext, 0, 0);
  }

  geometry.setAttribute('skinIndex', new THREE.Uint16BufferAttribute(skinIndexes, 4));
  geometry.setAttribute('skinWeight', new THREE.Float32BufferAttribute(skinWeights, 4));
  return { geometry, segmentWidth };
}

class BookSheet {
  constructor({
    index,
    totalSheets,
    frontUrl,
    backUrl,
    coverColorHex,
    isFrontCover,
    isBackCover,
    title,
  }) {
    this.index = index;
    this.totalSheets = totalSheets;
    this.isCover = isFrontCover || isBackCover;
    this.isFrontCover = isFrontCover;
    this.isBackCover = isBackCover;
    this.progress = 0; // 0 = right side (closed/unread), 1 = left side (flipped/read)
    this.prevTargetOpened = 0;
    this.flipDirection = 1;

    const width = this.isCover ? COVER_WIDTH : PAGE_WIDTH;
    const height = this.isCover ? COVER_HEIGHT : PAGE_HEIGHT;
    const depth = this.isCover ? COVER_DEPTH : PAGE_DEPTH;
    const segments = this.isCover ? 4 : PAGE_SEGMENTS;

    const { geometry, segmentWidth } = buildRiggedSheetGeometry(width, height, depth, segments);
    this.segmentWidth = segmentWidth;

    const edgeColor = this.isCover
      ? new THREE.Color(coverColorHex || '#D8CFC2')
      : new THREE.Color('#EFE9DF');

    const frontTex = loadPageTexture(frontUrl, title || 'Memory Book', coverColorHex || '#FAF5EC');
    const backTex = loadPageTexture(backUrl, 'Memory', '#FAF5EC');

    const edgeMat = new THREE.MeshStandardMaterial({
      color: edgeColor,
      roughness: this.isCover ? 0.65 : 0.85,
      metalness: 0.02,
    });

    const frontMat = new THREE.MeshStandardMaterial({
      map: frontTex,
      roughness: isFrontCover ? 0.48 : 0.24,
      metalness: 0.04,
      emissive: new THREE.Color(0x110c08),
      emissiveIntensity: 0.03,
    });

    const backMat = new THREE.MeshStandardMaterial({
      map: backTex,
      roughness: isBackCover ? 0.48 : 0.24,
      metalness: 0.04,
      emissive: new THREE.Color(0x110c08),
      emissiveIntensity: 0.03,
    });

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

    this.group = new THREE.Group();
    this.group.add(this.mesh);
  }

  snapToState(opened) {
    this.progress = opened ? 1 : 0;
    this.prevTargetOpened = this.progress;
  }

  update(delta, delayedPage, activeDrag) {
    const isOpened = delayedPage > this.index ? 1 : 0;
    if (isOpened !== this.prevTargetOpened) {
      this.flipDirection = isOpened > this.prevTargetOpened ? 1 : -1;
      this.prevTargetOpened = isOpened;
    }

    let targetProgress = isOpened;
    let speed = 5.4;

    if (activeDrag && activeDrag.sheetIndex === this.index) {
      targetProgress = THREE.MathUtils.clamp(activeDrag.progress, 0.02, 0.98);
      speed = 16.0;
    }

    const t = 1 - Math.exp(-speed * delta);
    this.progress += (targetProgress - this.progress) * t;

    const p = this.progress; // 0 (right) -> 1 (left)
    const isBookOpen = delayedPage > 0 && delayedPage < this.totalSheets;

    // Slight cradle lift when book is open flat on table
    const restRightAngle = isBookOpen ? -0.10 - this.index * 0.012 : 0;
    const restLeftAngle = isBookOpen
      ? -Math.PI + 0.10 + (this.totalSheets - 1 - this.index) * 0.012
      : -Math.PI;

    // Smooth cubic-style ease for base spine angle
    const hingeAngle = THREE.MathUtils.lerp(restRightAngle, restLeftAngle, p);

    // Turning curve intensity peaks mid-flip (sin(p * PI))
    const midTurn = Math.sin(p * Math.PI);

    // Dynamic Z stacking so pages rest neatly on left and right blocks without Z-fighting
    const rightDepth = -this.index * (PAGE_DEPTH + 0.0022);
    const leftDepth = -(this.totalSheets - 1 - this.index) * (PAGE_DEPTH + 0.0022);
    const liftZ = midTurn * 0.055;
    this.mesh.position.z = THREE.MathUtils.lerp(rightDepth, leftDepth, p) + liftZ;

    this.group.rotation.y = hingeAngle;

    const bones = this.bones;
    const nBones = bones.length;

    if (this.isCover) {
      for (let i = 0; i < nBones; i++) {
        bones[i].rotation.y = 0;
        bones[i].rotation.x = 0;
      }
      return;
    }

    // Distribute natural S-curve across inner bones (1..nBones-1)
    const dir = activeDrag && activeDrag.sheetIndex === this.index
      ? (activeDrag.deltaX < 0 ? 1 : -1)
      : this.flipDirection;

    for (let i = 1; i < nBones; i++) {
      const u = i / (nBones - 1); // 0 near spine -> 1 at outer page edge

      // Resting open-book arch: lifts near gutter then relaxes gracefully toward page edge
      let restBoneAngle = 0;
      if (isBookOpen) {
        const archShape = Math.sin(u * Math.PI * 1.45 - 0.15) * 0.014;
        restBoneAngle = THREE.MathUtils.lerp(-archShape, archShape, p);
      }

      // Dynamic page curl during flip: flexible paper trails behind sweep & corners lift
      const curlWave = Math.sin(u * Math.PI * 0.92) * 0.038 * midTurn * dir;
      const cornerTwist = Math.sin(u * Math.PI) * 0.012 * midTurn * dir;

      bones[i].rotation.y = restBoneAngle + curlWave;
      bones[i].rotation.x = cornerTwist;
    }
  }

  dispose() {
    this.mesh.geometry.dispose();
    this.materials.forEach((m) => {
      if (m.map) m.map.dispose();
      m.dispose();
    });
  }
}

// Engine state
let albumState = null;
let sheets = [];
let targetPage = 1; // 0 = closed front cover, 1..totalSheets = open spreads
let delayedPage = 1;
let isOrbitMode = false;
let lastNotifiedSpread = -1;
let lastPageStepTime = performance.now();

// Interactive pointer gesture tracking
const raycaster = new THREE.Raycaster();
const pointerNDC = new THREE.Vector2();
let activePointer = null;
let activeDrag = null;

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
    bookPivotGroup.remove(s.group);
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
  const sheetSpecs = [];

  // Sheet 0: Hardcover Front Board + Page 1 (left side of first spread)
  const firstPage = totalPages > 0 ? album.pages[0] : null;
  sheetSpecs.push({
    frontUrl: album.coverUrl,
    backUrl: firstPage ? firstPage.url : album.endpaperUrl || album.backCoverUrl,
    isFrontCover: true,
    isBackCover: false,
  });

  // Inner pages paired front/back cleanly
  let idx = 1;
  while (idx < totalPages) {
    const frontPage = album.pages[idx];
    const backPage = idx + 1 < totalPages ? album.pages[idx + 1] : null;
    const isFinalPhoto = backPage == null;
    sheetSpecs.push({
      frontUrl: frontPage.url,
      backUrl: backPage ? backPage.url : album.backCoverUrl,
      isFrontCover: false,
      isBackCover: isFinalPhoto,
    });
    idx += 2;
  }

  // If totalPages was odd (or 0), append clean Back Hardcover board
  if (sheetSpecs.length === 1 || !sheetSpecs[sheetSpecs.length - 1].isBackCover) {
    sheetSpecs.push({
      frontUrl: album.endpaperUrl || album.backCoverUrl,
      backUrl: album.backCoverUrl,
      isFrontCover: false,
      isBackCover: true,
    });
  }

  // Curved leather/linen spine mesh
  const spineGeo = new THREE.CylinderGeometry(
    0.045,
    0.045,
    COVER_HEIGHT,
    18,
    1,
    false,
    Math.PI * 0.5,
    Math.PI
  );
  const spineMat = new THREE.MeshStandardMaterial({
    color: new THREE.Color(album.spineHex || '#8C6D4F'),
    roughness: 0.62,
    metalness: 0.04,
  });
  spineMesh = new THREE.Mesh(spineGeo, spineMat);
  spineMesh.castShadow = true;
  spineMesh.receiveShadow = true;
  bookPivotGroup.add(spineMesh);

  sheetSpecs.forEach((spec, i) => {
    const sheet = new BookSheet({
      index: i,
      totalSheets: sheetSpecs.length,
      frontUrl: spec.frontUrl,
      backUrl: spec.backUrl,
      coverColorHex: album.coverHex,
      isFrontCover: spec.isFrontCover,
      isBackCover: spec.isBackCover,
      title: album.title,
    });
    bookPivotGroup.add(sheet.group);
    sheets.push(sheet);
  });

  const maxPage = Math.max(1, sheets.length);
  const desiredSpread = album.initialSpread != null ? album.initialSpread : 0;
  // Spread 0 opens Sheet 0 -> targetPage 1 so user immediately sees open 3D book spread
  targetPage = THREE.MathUtils.clamp(desiredSpread + 1, 0, Math.max(1, sheets.length - 1));
  delayedPage = targetPage;

  sheets.forEach((sheet, i) => {
    sheet.snapToState(delayedPage > i);
  });

  if (loadingBadge) {
    loadingBadge.classList.add('hidden');
  }
  notifySpreadChanged();
}

function notifySpreadChanged() {
  const currentSpread = Math.max(0, targetPage - 1);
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
    if (playSound && window.AndroidBookBridge && window.AndroidBookBridge.onPlayFlipSound) {
      window.AndroidBookBridge.onPlayFlipSound();
    }
    notifySpreadChanged();
  }
}

// Pointer / Touch Gesture Handling for Physical Page Curl & Tap Flip
renderer.domElement.addEventListener('pointerdown', (e) => {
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
    const hitSheetIdx = hits[0].object.userData.sheetIndex;
    const isRightPage = hits[0].point.x >= 0;
    const sheetToCurl = isRightPage
      ? Math.min(targetPage, sheets.length - 1)
      : Math.max(targetPage - 1, 0);

    activePointer = {
      pointerId: e.pointerId,
      startX: e.clientX,
      startY: e.clientY,
      isRightSide: isRightPage,
      hitSheetIndex: hitSheetIdx,
      curlSheetIndex: sheetToCurl,
      startedOpened: !isRightPage,
      moved: false,
    };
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
  }

  if (activePointer.curlSheetIndex >= 0 && Math.abs(dx) > 10) {
    const span = Math.max(window.innerWidth * 0.48, 140);
    // Right page dragged left -> progress 0..1; Left page dragged right -> progress 1..0
    const rawProgress = activePointer.startedOpened
      ? 1 - Math.max(0, dx) / span
      : Math.max(0, -dx) / span;

    activeDrag = {
      sheetIndex: activePointer.curlSheetIndex,
      progress: THREE.MathUtils.clamp(rawProgress, 0.02, 0.98),
      deltaX: dx,
    };
  }
});

function handlePointerEnd(e) {
  if (!activePointer || e.pointerId !== activePointer.pointerId) return;

  const dx = e.clientX - activePointer.startX;
  if (activeDrag) {
    if (!activePointer.startedOpened && dx < -48) {
      goToPage(targetPage + 1, true);
    } else if (activePointer.startedOpened && dx > 48) {
      goToPage(targetPage - 1, true);
    }
    activeDrag = null;
  } else if (!activePointer.moved && activePointer.hitSheetIndex >= 0) {
    if (activePointer.isRightSide) {
      goToPage(targetPage + 1, true);
    } else {
      goToPage(targetPage - 1, true);
    }
  }
  activePointer = null;
}

renderer.domElement.addEventListener('pointerup', handlePointerEnd);
renderer.domElement.addEventListener('pointercancel', () => {
  activePointer = null;
  activeDrag = null;
});

// Resize handling
window.addEventListener('resize', () => {
  camera.aspect = window.innerWidth / Math.max(window.innerHeight, 1);
  camera.updateProjectionMatrix();
  renderer.setSize(window.innerWidth, window.innerHeight);
});

// Smooth render loop
const clock = new THREE.Clock();

function animate() {
  requestAnimationFrame(animate);
  const delta = Math.min(clock.getDelta(), 0.05);
  const elapsed = clock.elapsedTime;

  if (Math.abs(delayedPage - targetPage) > 0.01) {
    const now = performance.now();
    const timeout = Math.abs(targetPage - delayedPage) > 2 ? 75 : 150;
    if (now - lastPageStepTime > timeout) {
      lastPageStepTime = now;
      if (targetPage > delayedPage) {
        delayedPage = Math.min(targetPage, delayedPage + 1);
      } else {
        delayedPage = Math.max(targetPage, delayedPage - 1);
      }
    }
  }

  // Gentle studio presentation float + automatic spine centering (closed vs open)
  bookStageGroup.position.y = Math.sin(elapsed * 1.1) * 0.022;
  const centerShiftX =
    delayedPage === 0
      ? -PAGE_WIDTH * 0.52
      : delayedPage >= sheets.length
        ? PAGE_WIDTH * 0.52
        : 0;
  bookPivotGroup.position.x += (centerShiftX - bookPivotGroup.position.x) * 0.1;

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
    goToPage(targetPage + 1, true);
  },
  turnPrevious() {
    goToPage(targetPage - 1, true);
  },
  goToSpread(spreadIndex) {
    goToPage(spreadIndex + 1, false);
  },
  closeCover() {
    goToPage(0, true);
  },
  setOrbitMode(enabled) {
    setControlsOrbit(enabled);
  },
  setCameraPreset(yawDeg, pitchDeg, distance = 3.85) {
    const phi = THREE.MathUtils.degToRad(Math.max(8, Math.min(84, 90 - pitchDeg)));
    const theta = THREE.MathUtils.degToRad(yawDeg);
    const sph = new THREE.Spherical(distance, phi, theta);
    const pos = new THREE.Vector3().setFromSpherical(sph).add(controls.target);
    camera.position.copy(pos);
    controls.update();
  },
  adjustZoom(factor) {
    const offset = camera.position.clone().sub(controls.target);
    const newLen = THREE.MathUtils.clamp(offset.length() / factor, 2.05, 6.8);
    offset.setLength(newLen);
    camera.position.copy(controls.target).add(offset);
    controls.update();
  },
};

if (window.AndroidBookBridge && window.AndroidBookBridge.onEngineReady) {
  window.AndroidBookBridge.onEngineReady();
}
