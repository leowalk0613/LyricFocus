/* =============================================================
   LyricFocus · 新版 UI 全量原型
   覆盖：首次引导 / 主页 / 样式（全部控件）/ 歌词源+AI / 白名单 /
        权限 / 关于（链接、日志、许可）/ 全部对话框
   数据仅在内存，不写入任何真实配置
   ============================================================= */

const S = {
  /* 引导 */
  welcomed: false, wStep: 0,
  /* 位置 */
  tab: 'home', sub: null,
  /* 播放 */
  focusEnabled: true, customAod: false, aodchange: false,
  running: true, song: '晴天', artist: '周杰伦', sourceHit: '网易云', hasUpdate: false,
  /* 行为 */
  lyricSource: 'auto', whitelistOn: false, syncMs: 0, hideIcon: false,
  /* 颜色 */
  textFromAlbum: false, textColorMode: 'white', preset: 0, textCustom: '#FF5C8A',
  bgType: 'default', bgCustom: '#1A1A1A',
  colorMode: false, opacity: 100,
  /* 字号排版 */
  sizeSp: 18, gravity: 'center', line1: 1, line2: 1,
  multiLine: false, mlHeight: 96, mlSpacing: 6, mlSize: 16,
  mlShowTrans: true, mlCurOnly: false, aodOnly: false,
  /* 内容 */
  swap: false, singleLine: false,
  /* 万象 */
  aodSize: 20, aodWidth: 90, aodSongInfo: 'all', aodLine1: 1, aodLine2: 1,
  aodIcon: true, aodIconSize: 100, aodGravity: 'center',
  aodColorMode: 'white', aodPreset: 0, aodCustom: '#8FD3FF',
  /* 歌词源细节 */
  localDir: '/Download/lyrics', lyriconCache: 128,
  aiEnabled: false, aiTranslateAll: false, aiPolish: false, aiCache: true,
  aiBaseUrl: 'https://api.deepseek.com/v1', aiKey: 'sk-************', aiModel: 'deepseek-chat',
  aiLang: '中文', aiTokens: 18420, aiConnect: '',
  /* 白名单 */
  whitelist: ['网易云音乐', 'QQ 音乐', 'Apple Music', '酷狗音乐', '汽水音乐', 'Spotify'],
  /* 权限 */
  perms: { notif: true, post: true, root: false, list: false, auto: true, battery: false },
  /* 其它 */
  theme: 'auto', logTab: 0
};

const COLORS = ['#FFFFFF', '#000000', '#FFD166', '#FF6B6B', '#4D96FF', '#6BCB77', '#B983FF', '#FF9F45', '#00C2A8'];
const COLOR_NAMES = ['白色', '黑色', '琥珀', '珊瑚', '天蓝', '青绿', '紫罗兰', '橙', '薄荷'];

const MODES = [
  ['off', '关闭', '不显示任何歌词，模块不注入任何 hook'],
  ['focus', '焦点通知', '锁屏、息屏与通知中心显示歌词'],
  ['aod', '万象息屏', '用自定义息屏布局，可显示完整歌词与歌名'],
  ['external', '外部渲染', '只推送歌词，交给 aodchange 等模块渲染']
];
const SRC_ITEMS = [
  ['auto', '自动匹配', '按播放器选源，失败依次回退'],
  ['netease', '网易云音乐', '有 ID 直拉，否则搜歌名；含翻译'],
  ['qq', 'QQ 音乐', '优先 QRC（含翻译）'],
  ['superlyric', 'SuperLyric 实时推送', '逐行推送，不支持多行与翻译互换'],
  ['lyricon', 'Lyricon', '一次加载完整歌词，支持多行'],
  ['lyricinfo', 'lyricInfo', '读取通知栏 MediaMetadata 里的 LRC'],
  ['local', '本地 LRC', '只匹配本地文件夹里的 .lrc'],
  ['lrclib', 'LRCLIB', '海外开源库，按歌名/歌手匹配']
];
const SRC_LABEL = Object.fromEntries(SRC_ITEMS.map(([k, t]) => [k, t]));

const PERMS = [
  ['notif', '通知访问权限', '监听音乐通知与媒体会话，同步当前歌词', true],
  ['post', '发送通知权限', '前台服务保活与发送焦点歌词通知', true],
  ['root', 'Root 权限', '应用内重启系统界面、查看 LSPosed 日志', false],
  ['list', '读取应用列表', '白名单里选择已安装的音乐应用', false],
  ['auto', '自启动权限', '开机与后台拉起服务，保持歌词服务运行', false],
  ['battery', '忽略电池优化', '减少后台被冻结，同步更稳定', false]
];
const PERM_LABEL = Object.fromEntries(PERMS.map(([k, t]) => [k, t]));

const pickers = {
  bgType: { title: '焦点通知背景', opts: [['default', '默认'], ['black', '纯黑'], ['white', '纯白'], ['custom', '自定义…'], ['album', '专辑取色']] },
  gravity: { title: '排版', opts: [['left', '靠左'], ['center', '居中'], ['right', '靠右']] },
  aodGravity: { title: '排版', opts: [['left', '靠左'], ['center', '居中'], ['right', '靠右']] },
  aodSongInfo: { title: '歌名显示', opts: [['all', '全部显示'], ['hideTitle', '隐藏歌名'], ['hideArtist', '隐藏歌手'], ['hideAll', '全部隐藏']] },
  aiLang: { title: '目标语言', opts: [['中文', '中文'], ['English', 'English'], ['日本語', '日本語'], ['한국어', '한국어']] },
  theme: { title: '外观', opts: [['auto', '跟随系统'], ['light', '浅色'], ['dark', '深色']] }
};
const labelOf = (key, val) => {
  const p = pickers[key];
  if (!p) return String(val);
  const f = p.opts.find(o => o[0] === String(val));
  return f ? f[1] : String(val);
};

/* ---------- 派生 ---------- */
const mode = () => !S.focusEnabled ? 'off' : S.aodchange ? 'external' : S.customAod ? 'aod' : 'focus';
const setMode = m => {
  S.focusEnabled = m !== 'off';
  S.aodchange = m === 'external';
  S.customAod = m === 'aod';
  /* 与原逻辑一致：切到万象息屏会把多行关掉（写回 multiLine=false） */
  if (m === 'aod') S.multiLine = false;
};
const bgAlbum = () => S.bgType === 'album';
const derived = () => {
  const monet = bgAlbum();
  return {
    monet,
    monetBgOnly: bgAlbum() && !S.textFromAlbum,
    textExtraction: !bgAlbum() && S.textFromAlbum,
    colorMode: S.colorMode && (bgAlbum() || S.textFromAlbum),
    anyExtraction: bgAlbum() || S.textFromAlbum
  };
};
const permReady = () => Object.values(S.perms).filter(Boolean).length;
const esc = s => String(s).replace(/&/g, '&amp;').replace(/"/g, '&quot;').replace(/</g, '&lt;');

/* ---------- 组件 ---------- */
const CHEV = '<svg class="chev" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M9 18l6-6-6-6"/></svg>';

function rowSwitch(title, sub, act, on, dis) {
  return `<div class="row${dis ? ' dis' : ''}" data-act="${act}">
    <div class="row-main"><div class="rt">${title}</div>${sub ? `<div class="rs">${sub}</div>` : ''}</div>
    <div class="sw${on ? ' on' : ''}"><i></i></div></div>`;
}
function rowArrow(title, sub, act, value, dis, tag) {
  return `<div class="row${dis ? ' dis' : ''}" data-act="${act}">
    <div class="row-main"><div class="rt">${title}</div>${sub ? `<div class="rs">${sub}</div>` : ''}</div>
    ${tag ? `<span class="tag ${tag.cls || ''}">${tag.text}</span>` : ''}
    ${value ? `<div class="rv">${value}</div>` : ''}${CHEV}</div>`;
}
function rowRadio(title, sub, on, act, dis) {
  return `<div class="row${dis ? ' dis' : ''}" data-act="${act}">
    <div class="row-main"><div class="rt">${title}</div>${sub ? `<div class="rs">${sub}</div>` : ''}</div>
    <div class="rb${on ? ' on' : ''}"></div></div>`;
}
function rowValue(title, sub, value, act, dis) {
  return `<div class="row${dis ? ' dis' : ''}" data-act="${act}">
    <div class="row-main"><div class="rt">${title}</div>${sub ? `<div class="rs">${sub}</div>` : ''}</div>
    <div class="rv">${value}</div>${CHEV}</div>`;
}
function rowSeg(title, sub, opts, cur, key, dis) {
  return `<div class="row${dis ? ' dis' : ''}" style="cursor:default">
    <div class="row-main"><div class="rt">${title}</div>${sub ? `<div class="rs">${sub}</div>` : ''}</div>
    <div class="seg">${opts.map(([v, l]) =>
      `<button data-act="set:${key}:${v}" class="${String(cur) === String(v) ? 'on' : ''}">${l}</button>`).join('')}</div></div>`;
}
function rowSlider(key, title, sub, min, max, step, unit, dis) {
  const v = S[key];
  const pct = ((v - min) / (max - min)) * 100;
  return `<div class="row" style="cursor:default">
    <div class="row-main"><div class="rt">${title}</div>${sub ? `<div class="rs">${sub}</div>` : ''}</div>
    <div class="rv" data-label="${key}">${v}${unit}</div></div>
    <div class="slider-wrap${dis ? ' dis' : ''}" ${dis ? '' : `data-slider="${key}" data-min="${min}" data-max="${max}" data-step="${step}" data-unit="${unit}"`}>
      <div class="slider"><div class="trk"><div class="fill" style="width:${pct}%"></div></div>
      <div class="thumb" style="left:${pct}%"></div></div></div>`;
}
function rowPalette(which, cur, dis) {
  return `<div class="palette${dis ? ' dis' : ''}">${COLORS.map((c, i) =>
    `<div class="chip${i === cur ? ' sel' : ''}" style="background:${c}" title="${COLOR_NAMES[i]}"
      data-act="preset:${which}:${i}"></div>`).join('')}</div>`;
}
function rowField(title, key, ph, dis) {
  return `<div class="row" style="cursor:default">
    <div class="row-main"><div class="rt">${title}</div></div></div>
    <div class="field${dis ? ' dis' : ''}"><input data-input="${key}" value="${esc(S[key])}" placeholder="${ph || ''}"></div>`;
}
function rowButton(label, act, primary, dis) {
  return `<div class="row${dis ? ' dis' : ''}" data-act="${act}" style="justify-content:center">
    <div class="rt" style="color:${primary ? 'var(--accent)' : 'var(--text)'};font-weight:${primary ? 600 : 400}">${label}</div></div>`;
}
const rowInfo = t => `<div class="mini" style="padding:0 16px 14px">${t}</div>`;
const card = inner => `<div class="card">${inner}</div>`;
const section = t => `<div class="section">${t}</div>`;
const banner = (title, text, btn) => `<div class="banner"><div><b>${title}</b><br>${text}</div>${btn ? `<div class="btn" data-act="${btn.act}">${btn.label}</div>` : ''}</div>`;

/* =============================================================
   欢迎引导
   ============================================================= */
function welcomePage() {
  const step = S.wStep;
  const needed = PERMS.filter(p => p[3]);
  const optional = PERMS.filter(p => !p[3]);
  const permRow = ([k, t, d]) => rowArrow(t, d, 'perm:' + k, '', false,
    S.perms[k] ? { text: '已授权', cls: 'ok' } : { text: '去开启', cls: 'warn' });

  let body = '';
  if (step === 0) {
    body = `
      <div class="w-head">
        <div class="icon">♪</div>
        <h1>欢迎使用 LyricFocus</h1>
        <p>把正在播放的歌词，实时显示在锁屏与息屏的焦点通知里。</p>
      </div>
      <div class="w-body">
        <div class="w-card">
          <h5>主要功能</h5>
          <ul>
            <li>锁屏 / AOD 焦点通知显示歌词</li>
            <li>多行歌词模式（3–8 行）</li>
            <li>万象息屏自定义布局</li>
            <li>多源歌词（网易云 / QQ / 本地 LRC / LRCLIB …）</li>
            <li>AI 在线翻译与润色</li>
            <li>专辑封面取色（Monet / 三色）</li>
          </ul>
        </div>
        <div class="w-card">
          <h5>工作方式</h5>
          <p>通过通知监听拿到当前歌曲，在线匹配歌词后注入系统界面，以焦点通知的形式展示。需要 LSPosed 勾选「系统界面」与「息屏」两个作用域。</p>
        </div>
      </div>`;
  } else if (step === 1) {
    body = `
      <div class="w-head">
        <h1 style="font-size:24px">必要权限</h1>
        <p>这两项是歌词服务运行的基础，缺一不可。</p>
      </div>
      <div class="w-body">
        ${card(needed.map(permRow).join(''))}
        <div class="w-card">
          <h5>须知</h5>
          <p>在 LSPosed 中勾选本模块，作用域：<br>
          · 系统界面（com.android.systemui）<br>
          · 息屏与锁屏编辑（com.miui.aod）<br>
          · 小米服务框架（com.xiaomi.xmsf，焦点认证）</p>
          <p style="margin-top:8px">若焦点通知不显示，请在 HyperIsland / HyperCeiler 中开启「移除焦点通知白名单」。</p>
        </div>
      </div>`;
  } else {
    body = `
      <div class="w-head">
        <h1 style="font-size:24px">其他权限</h1>
        <p>都是可选项，也可以稍后在「主页 → 权限与兼容」里配置。</p>
      </div>
      <div class="w-body">
        ${card(optional.map(permRow).join(''))}
        <div class="hintbox">点一下右侧状态即可在这一页直接授权（原型模拟，不会跳系统页）。</div>
      </div>`;
  }

  return `
    <div class="welcome${S.welcomed ? ' hide' : ''}" id="welcome">
      ${body}
      <div class="w-foot">
        <div class="dots">${[0, 1, 2].map(i => `<i class="${i === step ? 'on' : ''}"></i>`).join('')}</div>
        <div class="w-btns">
          <button data-act="w:prev" ${step === 0 ? 'disabled' : ''}>上一步</button>
          <button class="primary" data-act="w:next">${step === 2 ? '开始使用' : '下一步'}</button>
        </div>
      </div>
    </div>`;
}

/* =============================================================
   主页
   ============================================================= */
function homePage() {
  const m = mode();
  const ext = m === 'external';
  const aodMode = m === 'aod' ? '万象息屏（自定义）'
    : m === 'external' ? '外部渲染（aodchange）'
    : m === 'off' ? '已关闭'
    : S.multiLine ? `锁屏样式（多行·${S.mlHeight}dp）` : '锁屏样式';

  return `
  <div class="large-head"><div class="t">LyricFocus</div><div class="s">v1.9.4(OS4) · 全量 UI 原型</div></div>
  <div class="status${S.running && m !== 'off' ? '' : ' off'}">
    <div class="l1"><span class="dot"></span>${S.running && m !== 'off' ? '歌词服务运行中' : '歌词服务未运行'}
      <span class="hb" data-act="dialog:usage">?</span></div>
    <div class="l2">${S.song} <span style="opacity:.72;font-weight:400">— ${S.artist}</span></div>
    <div class="l3">AOD 模式：${aodMode}<br>歌词来源：${S.sourceHit} · 播放方式：${MODES.find(x => x[0] === m)[1]}</div>
  </div>

  ${section('播放方式')}
  ${card(MODES.map(([k, t, d]) => rowRadio(t, d, mode() === k, 'mode:' + k)).join(''))}
  ${ext ? banner('外部渲染已接管', '样式设置会整体禁用，切回其它方式后恢复。') : ''}
  ${m === 'off' ? banner('歌词已关闭', '所有 hook 都不会注入，锁屏/息屏不再显示歌词。') : ''}

  ${section('歌词')}
  ${card(
    rowArrow('歌词获取源', '8 个来源与匹配详情', 'sub:sources', SRC_LABEL[S.lyricSource]) +
    rowSwitch('音乐应用白名单', '仅白名单内应用会拉歌词', 'toggle:whitelistOn', S.whitelistOn) +
    rowArrow('管理白名单', `${S.whitelist.length} 个应用`, 'sub:whitelist', '', !S.whitelistOn) +
    rowSlider('syncMs', '歌词同步偏移', '偏慢向右调，偏快向左调', -2000, 2000, 50, ' ms', ext)
  )}

  ${section('外观与行为')}
  ${card(
    rowSwitch('隐藏桌面图标', '隐藏后可从通知或 LSPosed 进入', 'toggle:hideIcon', S.hideIcon) +
    rowArrow('权限与兼容', '通知访问、自启动、电池优化等', 'sub:perms', `${permReady()} / 6 就绪`)
  )}
  <div class="foot">重启系统界面与版本更新在右上角。数据不保存，也不影响已安装的 LyricFocus。</div>`;
}

/* =============================================================
   样式 hub
   ============================================================= */
function stylePage() {
  const m = mode();
  const colorSrc = (S.textFromAlbum || S.bgType === 'album') ? '封面取色' : '手动配色';
  const lineKind = m !== 'focus' ? '单行' : (S.multiLine ? `多行 · ${S.mlHeight}dp` : '单行');
  const summary = `${m === 'aod' ? '万象息屏' : m === 'external' ? '外部渲染' : m === 'off' ? '未启用' : '焦点通知'} · ${lineKind} · ${colorSrc}`;
  return `
  <div class="large-head"><div class="t">样式</div><div class="s">当前生效：${summary}</div></div>
  ${m === 'external' ? banner('外部渲染模式下样式不可调', '请在「主页 → 播放方式」切回焦点通知或万象息屏。') : ''}
  ${section('显示样式')}
  ${card(
    rowArrow('焦点通知与锁屏', '颜色、字号、排版、行数、翻译显示', 'sub:lock',
      m === 'focus' ? (S.multiLine ? '字号由多行接管' : '单行') : '',
      m === 'external' || m === 'off',
      m === 'aod' ? { text: '被万象接管', cls: 'grey' } : null) +
    rowArrow('多行模式', '一页显示多行歌词，独立调高度/行距/字号', 'sub:multi',
      S.multiLine ? `${S.mlHeight}dp` : '', m === 'external' || m === 'off',
      S.multiLine ? { text: '已开启', cls: 'ok' } : { text: '未启用', cls: 'grey' }) +
    rowArrow('万象息屏', '宽度、歌名、标题图标、颜色、排版', 'sub:aod',
      m === 'aod' ? '已启用' : '未启用', m === 'external' || m === 'off',
      m === 'aod' ? null : { text: '未启用', cls: 'grey' })
  )}
  <div class="hintbox">原来的四个颜色开关（Monet / 仅背景取色 / 文字取色 / 色彩模式）现在等价于「文字来源 + 背景来源 + 取色方案」三个选择，<b>写回的 prefs 键完全相同</b>。详情见「更多 → 功能对照」。</div>
  ${section('其它')}
  ${card(rowArrow('恢复默认样式', '把三个页面里的设置全部还原', 'dialog:reset', '', m === 'external' || m === 'off'))}
  <div class="foot">原来一页装完 90 个控件，现在拆成三页：锁屏基础样式、多行、万象息屏。</div>`;
}

/* =============================================================
   焦点通知与锁屏
   ============================================================= */
function lockPage() {
  const dis = mode() !== 'focus';
  const d = derived();
  const showOpacity = d.anyExtraction || S.bgType === 'custom';
  const manual = !S.textFromAlbum;

  return `
  ${dis ? banner('当前不是「焦点通知」', mode() === 'aod'
    ? '万象息屏已接管显示，这一页设置在切回焦点通知后生效。'
    : '外部渲染或已关闭时，样式设置不可用。',
    mode() === 'aod' ? { act: 'mode:focus', label: '切回' } : null) : ''}

  ${section('颜色')}
  ${card(
    rowSeg('文字颜色', '手动指定，或跟随专辑封面取色', [['false', '手动'], ['true', '跟随封面']], S.textFromAlbum, 'textFromAlbum', dis) +
    (manual ? rowPalette('text', S.textColorMode === 'custom' ? -1 : S.preset, dis) : '') +
    (manual ? rowButton(S.textColorMode === 'custom' ? `自定义颜色…（${S.textCustom}）` : '自定义颜色…', 'dialog:colorText', false, dis) : '') +
    rowValue('背景', '默认 / 纯黑 / 纯白 / 自定义 / 专辑取色', labelOf('bgType', S.bgType), 'pick:bgType', dis) +
    (S.bgType === 'custom' ? rowValue('背景颜色', '当前自定义值', S.bgCustom, 'dialog:colorBg', dis) : '') +
    (d.anyExtraction ? rowSwitch('色彩模式（三色）', '通知三色、文字两色；关闭则只用主色', 'toggle:colorMode', S.colorMode, dis) : '')
  )}
  ${showOpacity ? card(rowSlider('opacity', '取色透明度', '数值越低越透明，100 为完全不透明', 0, 100, 1, '%', dis)) : ''}
  ${rowInfo(`当前等价 prefs：monet=${d.monet} · monetBgOnly=${d.monetBgOnly} · textColorExtraction=${d.textExtraction} · colorMode=${d.colorMode}`)}

  ${section('字号与排版')}
  ${card(
    rowSlider('sizeSp', '歌词字号', S.multiLine ? '多行已开启，字号由「多行模式」页接管' : '', 12, 40, 1, ' sp', dis || S.multiLine) +
    rowSeg('排版', '', [['left', '靠左'], ['center', '居中'], ['right', '靠右']], S.gravity, 'gravity', dis) +
    rowSeg('第一行行数', '原文行数', [[1, '1 行'], [2, '2 行']], S.line1, 'line1', dis || S.multiLine) +
    rowSeg('第二行行数', '翻译行数', [[1, '1 行'], [2, '2 行']], S.line2, 'line2', dis || S.multiLine)
  )}

  ${section('内容')}
  ${card(
    rowSwitch('翻译与歌词位置互换', '仅当当前行有翻译时生效', 'toggle:swap', S.swap, dis) +
    rowSwitch('仅显示第一行', '隐藏第二行（翻译或歌词）', 'toggle:singleLine', S.singleLine, dis || S.multiLine) +
    (S.multiLine ? rowInfo('多行模式下字号、行数、「仅显示第一行」不可用；需要调整请去「多行模式」页') : '')
  )}`;
}

/* =============================================================
   多行模式（独立一页）
   ============================================================= */
function multiLinePage() {
  const m = mode();
  const dis = m !== 'focus';
  const on = S.multiLine && !dis;
  return `
  ${dis ? banner('多行只适用于「焦点通知」', m === 'aod'
    ? '万象息屏有自己的行数与字号设置，不受这里控制。'
    : '外部渲染或已关闭时，多行模式不可用。',
    m === 'aod' ? { act: 'mode:focus', label: '切回' } : null) : ''}
  ${section('多行显示')}
  ${card(
    rowSwitch('多行模式', '按所选行数一页刷新锁屏焦点；有翻译时原文与翻译交错填满行数', 'toggle:multiLine', S.multiLine, dis) +
    rowSlider('mlHeight', '通知高度', '焦点通知整体高度', 60, 160, 4, ' dp', !on) +
    rowSlider('mlSpacing', '行距', '', 0, 16, 1, ' dp', !on) +
    rowSlider('mlSize', '多行字号', '统一字号', 10, 24, 1, ' sp', !on)
  )}
  ${section('翻译')}
  ${card(
    rowSwitch('显示翻译歌词', '关闭后只显示原文', 'toggle:mlShowTrans', S.mlShowTrans, !on) +
    rowSwitch('仅当前行显示翻译', '开启后只在当前歌词下方显示翻译，后续行只显示原文', 'toggle:mlCurOnly', S.mlCurOnly, !on || !S.mlShowTrans)
  )}
  ${section('生效范围')}
  ${card(
    rowSwitch('仅 AOD 显示多行', '锁屏保持双行，息屏时显示多行', 'toggle:aodOnly', S.aodOnly, !on)
  )}
  <div class="hintbox">开启多行后，「焦点通知与锁屏」里的<b>歌词字号</b>、<b>第一行/第二行行数</b>、<b>仅显示第一行</b>会被禁用——它们由这一页接管。切到「万象息屏」时会自动关闭多行（与原逻辑一致）。</div>`;
}

/* =============================================================
   万象息屏
   ============================================================= */
function aodPage() {
  const dis = mode() !== 'aod';
  const showPalette = S.aodColorMode === 'preset';
  return `
  ${dis ? banner('万象息屏未启用', '这些设置只在「播放方式 = 万象息屏」时生效。',
    { act: 'mode:aod', label: '去开启' }) : ''}
  ${section('文字')}
  ${card(
    rowSlider('aodSize', '歌词字号', '', 12, 36, 1, ' sp', dis) +
    rowSlider('aodWidth', '歌词宽度', '占屏幕宽度比例', 50, 100, 1, '%', dis)
  )}
  ${section('歌名与图标')}
  ${card(
    rowValue('歌名显示', '控制歌名与歌手的显示', labelOf('aodSongInfo', S.aodSongInfo), 'pick:aodSongInfo', dis) +
    rowSwitch('标题图标', '在歌名左侧显示音乐应用图标', 'toggle:aodIcon', S.aodIcon, dis) +
    (S.aodIcon ? rowSlider('aodIconSize', '图标大小', '相对默认大小', 60, 160, 5, '%', dis) : '')
  )}
  ${section('行数与排版')}
  ${card(
    rowSeg('第一行行数', '', [[1, '1 行'], [2, '2 行']], S.aodLine1, 'aodLine1', dis) +
    rowSeg('第二行行数', '', [[1, '1 行'], [2, '2 行']], S.aodLine2, 'aodLine2', dis) +
    rowSeg('排版', '', [['left', '靠左'], ['center', '居中'], ['right', '靠右']], S.aodGravity, 'aodGravity', dis)
  )}
  ${section('颜色')}
  ${card(
    rowSeg('歌词颜色', '', [['white', '白色'], ['album', '专辑取色'], ['preset', '推荐色']], S.aodColorMode, 'aodColorMode', dis) +
    (showPalette ? rowPalette('aod', S.aodColorMode === 'custom' ? -1 : S.aodPreset, dis) : '') +
    rowButton(S.aodColorMode === 'custom' ? `自定义颜色…（${S.aodCustom}）` : '自定义颜色…', 'dialog:colorAod', false, dis)
  )}`;
}

/* =============================================================
   歌词获取源 + AI
   ============================================================= */
function sourcesPage() {
  const items = SRC_ITEMS.map(([k, t, d]) =>
    rowRadio(t, d, S.lyricSource === k, 'src:' + k)).join('');

  let detail = '';
  if (S.lyricSource === 'local') {
    detail = card(`<div class="kv"><span>当前目录</span><code>${S.localDir}</code></div>` +
      rowButton('选择文件夹', 'act:pickFolder', false) +
      rowButton('恢复应用默认目录', 'act:resetFolder', false));
  } else if (S.lyricSource === 'lyricon') {
    detail = card(`<div class="kv"><span>缓存歌词</span><code>${S.lyriconCache} 首</code></div>` +
      rowButton('清空缓存', 'act:clearLyricon', false));
  } else if (S.lyricSource === 'superlyric') {
    detail = card(`<div class="kv"><span>说明</span><code>实时逐行推送，无完整时间轴</code></div>
      <div class="kv"><span>影响</span><code>多行 / 翻译互换 / 第二行行数会被禁用</code></div>`);
  } else if (S.lyricSource === 'lyricinfo') {
    detail = card(`<div class="kv"><span>说明</span><code>需播放器在通知里附带 LRC</code></div>`);
  }

  return `
  ${section('当前歌曲')}
  ${card(
    `<div class="kv"><span>通知标题</span><code>${S.song} — ${S.artist}</code></div>
     <div class="kv"><span>专辑</span><code>叶惠美</code></div>
     <div class="kv"><span>歌词匹配</span><code>网易云 · 128 行</code></div>
     <div class="kv"><span>歌词来源</span><code>${SRC_LABEL[S.lyricSource]}</code></div>
     <div class="kv"><span>是否含翻译</span><code>是（21 行）</code></div>
     <div class="kv"><span>AI 生成</span><code>否</code></div>`
  )}
  ${section('选择歌词源')}
  ${card(items)}
  ${detail}
  ${section('AI 增强')}
  ${card(
    rowSwitch('启用 AI 翻译', '歌词没有译文时调用你配置的接口', 'toggle:aiEnabled', S.aiEnabled) +
    rowSwitch('翻译所有歌词', '用 AI 译文覆盖已有翻译', 'toggle:aiTranslateAll', S.aiTranslateAll, !S.aiEnabled) +
    rowSwitch('AI 润色原文', '对原文做轻量润色与断句', 'toggle:aiPolish', S.aiPolish, !S.aiEnabled) +
    rowSwitch('缓存 AI 结果', '同一首歌不重复请求', 'toggle:aiCache', S.aiCache, !S.aiEnabled)
  )}
  ${card(
    rowField('Base URL', 'aiBaseUrl', 'https://api.deepseek.com/v1', !S.aiEnabled) +
    rowField('API Key', 'aiKey', 'sk-…', !S.aiEnabled) +
    rowField('模型名', 'aiModel', 'deepseek-chat', !S.aiEnabled) +
    rowValue('目标语言', '', labelOf('aiLang', S.aiLang), 'pick:aiLang', !S.aiEnabled) +
    rowArrow('连通性检测', '发送一条测试请求', 'act:testAi', S.aiConnect || '未检测', !S.aiEnabled) +
    `<div class="kv"><span>累计 tokens</span><code>${S.aiTokens}</code></div>` +
    rowButton('清空 AI 缓存', 'act:clearAi', false, !S.aiEnabled)
  )}
  <div class="foot">选中某个来源后，下方才展开它自己的附加项（文件夹 / 缓存 / 说明）。</div>`;
}

/* =============================================================
   应用白名单
   ============================================================= */
function whitelistPage() {
  const list = S.whitelist.length
    ? S.whitelist.map(n => `<div class="li"><div class="nm">${n}</div><div class="rm" data-act="wl:del:${esc(n)}">移除</div></div>`).join('')
    : '<div class="li"><div class="nm" style="color:var(--text3)">列表为空</div></div>';
  return `
  ${card(rowSwitch('启用白名单', '仅白名单内应用播放时会显示歌词', 'toggle:whitelistOn', S.whitelistOn))}
  ${section('已添加 · ' + S.whitelist.length)}
  ${card(list)}
  ${card(
    rowArrow('添加应用', '从已安装应用里选择', 'dialog:appPicker', '', !S.whitelistOn) +
    rowArrow('添加包名', '手动输入包名', 'dialog:addPackage', '', !S.whitelistOn) +
    rowArrow('恢复默认列表', '常见的音乐应用', 'act:resetWl', '', !S.whitelistOn)
  )}
  <div class="hintbox">白名单为空时不会拉取任何歌词；关闭白名单则所有应用都生效。</div>`;
}

/* =============================================================
   权限
   ============================================================= */
function permsPage() {
  const req = PERMS.filter(p => p[3]).map(p => rowArrow(p[1], p[2], 'perm:' + p[0], '', false,
    S.perms[p[0]] ? { text: '已授权', cls: 'ok' } : { text: '去开启', cls: 'warn' })).join('');
  const opt = PERMS.filter(p => !p[3]).map(p => rowArrow(p[1], p[2], 'perm:' + p[0], '', false,
    S.perms[p[0]] ? { text: '已授权', cls: 'ok' } : { text: '去设置', cls: 'warn' })).join('');
  return `
  ${section('必要权限')}
  ${card(req)}
  ${section('其他权限（可选）')}
  ${card(opt)}
  <div class="foot">原型里点一下即可切换状态；真实版本会跳到对应系统设置页。</div>`;
}

/* =============================================================
   更多 / 关于
   ============================================================= */
function aboutPage() {
  const d = derived();
  return `
  <div class="large-head"><div class="t">更多</div><div class="s">版本、链接、日志与开发者信息</div></div>
  ${section('应用')}
  ${card(
    rowArrow('版本', 'LyricFocus', 'dialog:update', 'v1.9.4(OS4)') +
    rowArrow('系统要求', 'HyperOS 4 · Android 17 · LSPosed API 102', 'dialog:sysreq', '') +
    rowValue('外观', '跟随系统或手动指定', S.theme === 'auto' ? '跟随系统' : S.theme === 'light' ? '浅色' : '深色', 'pick:theme')
  )}
  ${section('项目信息以及联系作者')}
  ${card(
    rowArrow('GitHub 仓库', 'leowalk0613/LyricFocus', 'dialog:link', '') +
    rowArrow('Gitee 仓库', '国内镜像', 'dialog:link', '') +
    rowArrow('123 网盘', '备用下载', 'dialog:link', '') +
    rowArrow('反馈问题', 'GitHub Issues', 'dialog:link', '') +
    rowArrow('联系邮箱', '邮件反馈', 'dialog:email', '') +
    rowArrow('酷安作者', '关注更新', 'dialog:link', '')
  )}
  ${section('获取日志')}
  ${card(
    rowArrow('自动扫描日志', 'Root 读取 LSPosed 日志', 'dialog:logs', '') +
    rowArrow('手动选择文件', '从文件管理器选 zip 或 txt', 'dialog:logs', '')
  )}
  ${section('引导')}
  ${card(rowArrow('重新播放欢迎引导', '回到首次启动的三步引导', 'dialog:replay', ''))}
  ${section('开发者')}
  ${card(
    `<div class="kv"><span>monet</span><code>${d.monet}</code></div>
     <div class="kv"><span>monetBgOnly</span><code>${d.monetBgOnly}</code></div>
     <div class="kv"><span>textColorExtraction</span><code>${d.textExtraction}</code></div>
     <div class="kv"><span>colorMode</span><code>${d.colorMode}</code></div>` +
    rowArrow('查看完整状态', '当前所有选择的键值', 'dialog:state', '') +
    rowArrow('功能对照表', '每个原功能现在在哪', 'dialog:mapping', '')
  )}
  ${section('许可证与致谢')}
  ${card(
    rowArrow('MIT License', '', 'dialog:mit', '') +
    rowArrow('致谢', '开源组件与参考实现', 'dialog:credits', '')
  )}
  <div class="foot">Copyright © 2026 leowalk0613<br>这是 UI 方案原型，不是可用的模块版本。</div>`;
}

/* =============================================================
   尺寸/滚动等渲染
   ============================================================= */
const $ = s => document.querySelector(s);
const contentEl = $('#content');
const topbar = $('#topbar');
const panel = $('#panel');

function title() {
  if (S.sub) return { lock: '焦点通知与锁屏', multi: '多行模式', aod: '万象息屏', sources: '歌词获取源', whitelist: '应用白名单', perms: '权限与兼容' }[S.sub] || '';
  return { home: 'LyricFocus', style: '样式', about: '更多' }[S.tab] || '';
}

function render() {
  /* 欢迎页 */
  const w = $('#welcome');
  if (S.welcomed) {
    if (w) w.classList.add('hide');
    setTimeout(() => { const n = $('#welcome'); if (n && S.welcomed) n.remove(); }, 420);
  } else if (!w) {
    $('#phone').insertAdjacentHTML('beforeend', welcomePage());
    return;
  } else {
    const holder = document.createElement('div');
    holder.innerHTML = welcomePage();
    w.replaceWith(holder.firstElementChild);
    return;
  }

  const y = contentEl.scrollTop;
  contentEl.innerHTML = S.tab === 'home' ? homePage() : S.tab === 'style' ? stylePage() : aboutPage();
  contentEl.scrollTop = y;
  $('#topTitle').textContent = title();
  topbar.classList.toggle('scrolled', y > 40);
  $('#restartBtn').classList.toggle('dis', !S.perms.root);
  $('#updateBtn').classList.toggle('warn', !!S.hasUpdate);

  if (S.sub) {
    $('#panelTitle').textContent = title();
    const py = $('#panelBody').scrollTop;
    $('#panelBody').innerHTML = S.sub === 'lock' ? lockPage()
      : S.sub === 'multi' ? multiLinePage()
      : S.sub === 'aod' ? aodPage()
      : S.sub === 'sources' ? sourcesPage()
      : S.sub === 'whitelist' ? whitelistPage() : permsPage();
    $('#panelBody').scrollTop = py;
    panel.classList.add('open');
  } else {
    panel.classList.remove('open');
  }

  const tabs = [
    ['home', '主页', 'M3 10.5 12 3l9 7.5V21H3z', true],
    ['style', '样式', 'M12 3a9 9 0 1 0 0 18c1.1 0 2-.9 2-2 0-.5-.2-1-.6-1.4-.3-.4-.4-.8-.4-1.1 0-.8.7-1.5 1.5-1.5H16a5 5 0 0 0 5-5c0-3.9-4-7-9-7z', false],
    ['about', '更多', 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm0 5.5a1.6 1.6 0 1 1 0 3.2 1.6 1.6 0 0 1 0-3.2zM13.6 17h-3.2v-1.4h.9v-2.9h-.9v-1.4h2.3v4.3h.9z', false]
  ];
  $('#tabbar').innerHTML = tabs.map(([k, label, path, fill]) =>
    `<div class="tab${S.tab === k && !S.sub ? ' on' : ''}" data-act="tab:${k}">
      <svg viewBox="0 0 24 24" fill="${S.tab === k && !S.sub && fill ? 'currentColor' : 'none'}" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round"><path d="${path}"/></svg>
      <span>${label}</span></div>`).join('');

  bindSliders();
}

function bindSliders() {
  document.querySelectorAll('[data-slider]').forEach(el => {
    const key = el.dataset.slider;
    const min = +el.dataset.min, max = +el.dataset.max, step = +el.dataset.step, unit = el.dataset.unit;
    const fill = el.querySelector('.fill');
    const thumb = el.querySelector('.thumb');
    const label = document.querySelector(`[data-label="${key}"]`);
    const set = clientX => {
      const rect = el.querySelector('.slider').getBoundingClientRect();
      let pct = (clientX - rect.left) / rect.width;
      pct = Math.max(0, Math.min(1, pct));
      let v = min + pct * (max - min);
      v = Math.round(v / step) * step;
      v = Math.max(min, Math.min(max, v));
      S[key] = v;
      const p = ((v - min) / (max - min)) * 100;
      fill.style.width = p + '%';
      thumb.style.left = p + '%';
      if (label) label.textContent = v + unit;
    };
    const move = e => set(e.clientX);
    const up = () => {
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', up);
    };
    el.addEventListener('pointerdown', e => {
      e.preventDefault();
      set(e.clientX);
      window.addEventListener('pointermove', move);
      window.addEventListener('pointerup', up);
    });
  });
}

/* =============================================================
   弹层基础
   ============================================================= */
function closeOverlays() {
  document.querySelectorAll('.backdrop,.dialog-wrap').forEach(n => {
    n.classList.remove('on');
    setTimeout(() => n.remove(), 240);
  });
}
function sheet(title, bodyHtml, onMount) {
  const wrap = document.createElement('div');
  wrap.className = 'backdrop';
  wrap.innerHTML = `<div class="sheet"><h4>${title}</h4>${bodyHtml}</div>`;
  $('#phone').appendChild(wrap);
  requestAnimationFrame(() => wrap.classList.add('on'));
  wrap.addEventListener('click', e => {
    if (e.target === wrap) closeOverlays();
  });
  if (onMount) onMount(wrap);
  return wrap;
}
function dialog(title, bodyHtml, opts) {
  opts = opts || {};
  const wrap = document.createElement('div');
  wrap.className = 'dialog-wrap';
  wrap.innerHTML = `<div class="dialog"><h3>${title}</h3>
    <div class="body">${bodyHtml}</div>
    <div class="acts">
      <button data-x="cancel">${opts.cancel || '关闭'}</button>
      ${opts.confirm ? `<button class="primary${opts.danger ? ' danger' : ''}" data-x="ok">${opts.confirm}</button>` : ''}
    </div></div>`;
  $('#phone').appendChild(wrap);
  requestAnimationFrame(() => wrap.classList.add('on'));
  wrap.addEventListener('click', e => {
    const b = e.target.closest('button');
    if (b) {
      if (b.dataset.x === 'ok') { if (opts.onConfirm) opts.onConfirm(); closeOverlays(); }
      else if (b.dataset.x === 'cancel') closeOverlays();
      return;
    }
    if (e.target === wrap) closeOverlays();
  });
  if (opts.onMount) opts.onMount(wrap);
  return wrap;
}

/* ---------- 选择器 ---------- */
function openPicker(key) {
  const p = pickers[key];
  if (!p) return;
  const cur = String(S[key]);
  sheet(p.title, p.opts.map(([v, l]) =>
    `<div class="opt${v === cur ? ' on' : ''}" data-v="${v}">${l}<span class="ck">✓</span></div>`).join(''),
    wrap => wrap.addEventListener('click', e => {
      const opt = e.target.closest('.opt');
      if (!opt) return;
      S[key] = opt.dataset.v;
      if (key === 'theme') applyTheme();
      closeOverlays();
      render();
    }));
}

/* ---------- 颜色选择器 ---------- */
function hexToRgb(h) {
  h = h.replace('#', '');
  if (h.length === 3) h = h.split('').map(c => c + c).join('');
  return [parseInt(h.slice(0, 2), 16) || 0, parseInt(h.slice(2, 4), 16) || 0, parseInt(h.slice(4, 6), 16) || 0];
}
const rgbToHex = (r, g, b) => '#' + [r, g, b].map(v => Math.max(0, Math.min(255, v)).toString(16).padStart(2, '0')).join('').toUpperCase();

function openColorPicker(fromKey) {
  const key = fromKey === 'text' ? 'textCustom' : fromKey === 'bg' ? 'bgCustom' : 'aodCustom';
  const title = fromKey === 'text' ? '文字颜色' : fromKey === 'bg' ? '背景颜色' : '万象歌词颜色';
  let [r, g, b] = hexToRgb(S[key]);
  const wrap = document.createElement('div');
  wrap.className = 'dialog-wrap';
  wrap.innerHTML = `<div class="dialog" style="width:314px">
    <h3>${title}</h3>
    <div style="height:56px;border-radius:12px;margin:4px 0 12px;background:${S[key]};box-shadow:inset 0 0 0 1px rgba(0,0,0,.12)" id="cpPrev"></div>
    <div class="field" style="padding:0 0 10px"><input id="cpHex" value="${S[key].toUpperCase()}"></div>
    ${[['R', r], ['G', g], ['B', b]].map(([n, v], i) =>
      `<div style="display:flex;align-items:center;gap:10px;padding:0 0 6px">
        <span class="mini" style="width:14px">${n}</span>
        <input type="range" min="0" max="255" value="${v}" data-c="${i}" style="flex:1">
        <span class="mini" style="width:30px;text-align:right" data-cv="${i}">${v}</span></div>`).join('')}
    <div class="acts"><button data-x="cancel">取消</button><button class="primary" data-x="ok">确定</button></div>
  </div>`;
  $('#phone').appendChild(wrap);
  requestAnimationFrame(() => wrap.classList.add('on'));

  const sync = () => {
    const hex = rgbToHex(r, g, b);
    wrap.querySelector('#cpPrev').style.background = hex;
    wrap.querySelector('#cpHex').value = hex;
    [r, g, b].forEach((v, i) => {
      wrap.querySelector(`[data-cv="${i}"]`).textContent = v;
      wrap.querySelector(`[data-c="${i}"]`).value = v;
    });
  };
  wrap.querySelectorAll('input[type=range]').forEach(inp => {
    inp.addEventListener('input', () => {
      const i = +inp.dataset.c;
      const v = +inp.value;
      if (i === 0) r = v; else if (i === 1) g = v; else b = v;
      sync();
    });
  });
  wrap.querySelector('#cpHex').addEventListener('change', e => {
    const [nr, ng, nb] = hexToRgb(e.target.value);
    r = nr; g = ng; b = nb;
    sync();
  });
  wrap.addEventListener('click', e => {
    const b2 = e.target.closest('button');
    if (b2) {
      if (b2.dataset.x === 'ok') {
        S[key] = rgbToHex(r, g, b);
        if (fromKey === 'text') { S.textColorMode = 'custom'; S.textFromAlbum = false; }
        if (fromKey === 'bg') S.bgType = 'custom';
        if (fromKey === 'aod') S.aodColorMode = 'custom';
        closeOverlays();
        render();
      } else closeOverlays();
    } else if (e.target === wrap) closeOverlays();
  });
}

/* ---------- 日志 ---------- */
const LOGS = [
  ['Xposed', '11-28 20:41:02.315 I/LyricFocus_Xposed: hook installed in com.android.systemui\n11-28 20:41:02.402 I/LyricFocus_Xposed: focus controller ready\n11-28 20:41:05.118 I/LyricFocus: style snapshot applied (size=18sp, lines=1)'],
  ['LyricService', '11-28 20:41:03.010 I/LyricFocus: notif update: 晴天 — 周杰伦\n11-28 20:41:03.055 I/LyricFocus: source=netease, lines=128, trans=21\n11-28 20:41:03.060 I/LyricFocus: sync offset = 0ms'],
  ['AOD', '11-28 20:41:06.220 I/LyricFocus_AOD: focus view attached\n11-28 20:41:06.240 I/LyricFocus_AOD: custom aod layout = false']
];
function openLogs(tab) {
  S.logTab = tab || 0;
  const body = () => `
    <div class="logtabs">${LOGS.map(([n], i) => `<button data-x="tab" data-i="${i}" class="${i === S.logTab ? 'on' : ''}">${n}</button>`).join('')}</div>
    <div class="logbox" id="logbox">${LOGS[S.logTab][1]}</div>
    <div style="margin-top:10px;display:flex;gap:8px">
      <button data-x="copy" style="flex:1;height:36px;border:0;border-radius:10px;background:var(--line2);color:var(--text);font:inherit;font-size:13px;cursor:pointer">复制日志</button>
    </div>`;
  const wrap = dialog('日志', body(), { cancel: '关闭' });
  wrap.addEventListener('click', e => {
    const t = e.target.closest('[data-x="tab"]');
    if (t) {
      S.logTab = +t.dataset.i;
      wrap.querySelector('.body').innerHTML = body();
      return;
    }
    if (e.target.closest('[data-x="copy"]')) {
      dialog('已复制', '日志内容已复制到剪贴板（原型模拟）。', { cancel: '好' });
    }
  });
}

/* ---------- 应用选择器 ---------- */
const ALL_APPS = ['网易云音乐', 'QQ 音乐', 'Apple Music', '酷狗音乐', '酷我音乐', '汽水音乐', 'Spotify', '汽水音乐 HD', 'Bilibili', '喜马拉雅', '咪咕音乐', 'QQ'];
function openAppPicker() {
  const wrap = document.createElement('div');
  wrap.className = 'dialog-wrap';
  wrap.innerHTML = `<div class="dialog" style="width:314px;height:70%">
    <h3>添加应用</h3>
    <div class="field" style="padding:0 0 10px"><input id="appSearch" placeholder="搜索应用或包名"></div>
    <div class="body" id="appList" style="max-height:none;flex:1"></div>
    <div class="acts"><button data-x="cancel">取消</button></div>
  </div>`;
  $('#phone').appendChild(wrap);
  requestAnimationFrame(() => wrap.classList.add('on'));

  const list = (q) => ALL_APPS.filter(n => !q || n.includes(q)).map((n, i) =>
    `<div class="li" data-x="add" data-n="${esc(n)}"><div class="nm">${n}</div>
      <span class="tag ${S.whitelist.includes(n) ? 'ok' : ''}">${S.whitelist.includes(n) ? '已添加' : '添加'}</span></div>`).join('')
    || '<div class="li"><div class="nm" style="color:var(--text3)">没有匹配的应用</div></div>';

  const mount = () => {
    wrap.querySelector('#appList').innerHTML = list(wrap.querySelector('#appSearch').value);
  };
  mount();
  wrap.querySelector('#appSearch').addEventListener('input', e => {
    const q = e.target.value.trim();
    wrap.querySelector('#appList').innerHTML = list(q);
  });
  wrap.addEventListener('click', e => {
    const add = e.target.closest('[data-x="add"]');
    if (add) {
      const n = add.dataset.n;
      if (!S.whitelist.includes(n)) S.whitelist.push(n);
      closeOverlays(); render(); return;
    }
    if (e.target.closest('button') || e.target === wrap) closeOverlays();
  });
}

/* ---------- 添加包名 ---------- */
function openAddPackage() {
  const wrap = document.createElement('div');
  wrap.className = 'dialog-wrap';
  wrap.innerHTML = `<div class="dialog" style="width:300px">
    <h3>添加包名</h3>
    <div class="body"><div class="field" style="padding:0"><input id="pkgInput" placeholder="com.example.music"></div></div>
    <div class="acts"><button data-x="cancel">取消</button><button class="primary" data-x="ok">添加</button></div>
  </div>`;
  $('#phone').appendChild(wrap);
  requestAnimationFrame(() => wrap.classList.add('on'));
  wrap.addEventListener('click', e => {
    const b = e.target.closest('button');
    if (b) {
      if (b.dataset.x === 'ok') {
        const v = wrap.querySelector('#pkgInput').value.trim();
        if (v) S.whitelist.push(v);
        closeOverlays(); render();
      } else closeOverlays();
    } else if (e.target === wrap) closeOverlays();
  });
}

/* ---------- 功能对照表 ---------- */
const MAPPING = [
  ['欢迎引导 3 页', '首次启动的三步引导（介绍 / 必要权限 / 其他权限）'],
  ['焦点通知歌词总开关', '主页 › 播放方式 ›「关闭」'],
  ['万象息屏（自定义）AOD', '主页 › 播放方式 ›「万象息屏」'],
  ['外部渲染（纯推送）', '主页 › 播放方式 ›「外部渲染」'],
  ['音乐应用白名单 + 管理', '主页 › 歌词 › 开关 + 管理白名单'],
  ['歌词获取源', '主页 › 歌词 › 歌词获取源（8 个来源）'],
  ['歌词同步偏移', '主页 › 歌词 › 滑动条'],
  ['隐藏桌面图标', '主页 › 外观与行为'],
  ['权限设置 6 项', '主页 › 权限与兼容（一页）'],
  ['歌词与翻译位置互换', '样式 › 焦点通知与锁屏 › 内容'],
  ['仅显示第一行', '样式 › 焦点通知与锁屏 › 内容'],
  ['Monet 动态取色', '文字来源 + 背景来源 都选「跟随封面」'],
  ['仅背景取色', '背景=专辑取色 + 文字=手动'],
  ['通知文字取色', '文字来源=跟随封面 + 背景=非专辑'],
  ['焦点通知背景（5 选）', '样式 › 焦点通知与锁屏 › 背景'],
  ['色彩模式（三色）', '样式 › 焦点通知与锁屏 › 色彩模式开关'],
  ['取色透明度', '同一页面（按条件出现）'],
  ['锁定样式 · 多行模式 + 5 参数', '样式 › 多行模式（独立一页）'],
  ['歌词字号 / 排版 / 第一行 / 第二行', '样式 › 焦点通知与锁屏 › 字号与排版'],
  ['文字颜色（白/黑/推荐/自定义）', '样式 › 焦点通知与锁屏 › 色板 + 自定义颜色'],
  ['万象息屏 · 字号/宽度/歌名/图标/行数/排版/颜色', '样式 › 万象息屏（五节）'],
  ['歌词源调试信息（8 项）', '歌词源 › 当前歌曲'],
  ['AI 翻译 / 翻译所有 / 润色 / 缓存', '歌词源 › AI 增强'],
  ['Base URL / Key / 模型 / 语言', '同一处输入框'],
  ['连通性检测 / tokens / 清缓存', '同一处'],
  ['本地 LRC 目录与重置', '选中「本地 LRC」后展开'],
  ['Lyricon 清空缓存', '选中「Lyricon」后展开'],
  ['白名单：添加应用/添加包名/恢复默认', '白名单页（含搜索选择器）'],
  ['使用说明', '主页状态卡「?」'],
  ['重启系统界面 / 检查更新', '主界面右上角两个图标（常驻）'],
  ['版本 / 系统要求 / 外观', '更多 › 应用'],
  ['GitHub / Gitee / 123 网盘 / 反馈 / 邮箱 / 酷安', '更多 › 项目信息以及联系作者'],
  ['自动扫描日志 / 手动选择文件', '更多 › 获取日志（含三标签查看器与复制）'],
  ['MIT / 致谢', '更多 › 许可证与致谢'],
  ['连点 Logo 5 次重置引导', '更多 › 重新播放欢迎引导（同样效果）']
];
function openMapping() {
  dialog('功能对照表', MAPPING.map(([a, b]) =>
    `<div class="kv"><span>${a}</span><code>${b}</code></div>`).join(''), { cancel: '关闭' });
}

/* ---------- 其它对话框 ---------- */
function openLinkDialog() {
  dialog('外部链接', '原型不跳转，正式版本会打开对应网页。', { cancel: '好' });
}
function openEmail() {
  dialog('联系邮箱', 'leowalk0613@example.com<br><span class="mini">原型不发送邮件</span>', { cancel: '好' });
}
function openUpdate() {
  dialog('版本与更新', `<div style="text-align:center;margin-bottom:10px">
      <div style="font-size:22px;font-weight:700;color:var(--text)">v1.9.4</div>
      <div class="mini">当前已是最新版本</div></div>
    <div class="mini">下载渠道</div>
    <div style="margin:6px 0 12px;color:var(--accent)">GitHub · Gitee · 123 云盘</div>
    <div class="mini">更新说明</div>
    <div style="margin-top:6px">· UI 重做：播放方式改为单选，样式拆成两页<br>· 修复多行模式下翻译行数不生效</div>`,
    { cancel: '关闭' });
}
function openSysreq() {
  dialog('系统要求',
    `· 系统：小米 HyperOS 4.0+（本包 OS4 专用）<br>
     · Android 17（API 37），minSdk 31<br>
     · 框架：LSPosed 2.0（API 102）<br>
     · 作用域：com.android.systemui、com.miui.aod、com.xiaomi.xmsf<br>
     · 必要权限：通知访问、发送通知<br>
     · 可选：Root、读取应用列表、忽略电池优化<br><br>
     注：需移除系统级焦点通知白名单限制，可通过 HyperIsland / HyperCeiler 实现。`,
    { cancel: '好' });
}
function openCredits() {
  dialog('致谢',
    `· Miuix — Compose UI 组件库<br>
     · libxposed API 102<br>
     · SuperLyricApi / Lyricon subscriber<br>
     · 以及所有反馈问题的用户`, { cancel: '好' });
}
function openMit() {
  dialog('MIT License',
    'Copyright (c) 2026 leowalk0613<br><br>Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction…',
    { cancel: '好' });
}
function openUsage() {
  dialog('使用说明',
    `<b>1. 授权并启动</b><br>在主页授予通知访问权限，服务会自动拉起。<br><br>
     <b>2. 选播放方式</b><br>一般用「焦点通知」即可；想要完整歌词与自定义布局，选「万象息屏」；装了 aodchange 之类模块，选「外部渲染」。<br><br>
     <b>3. 调样式</b><br>样式页两个入口：焦点通知与锁屏、万象息屏。颜色只需选「来源」，其余自动跟随。<br><br>
     <b>4. 不显示？</b><br>检查 LSPosed 作用域是否勾了系统界面与息屏，必要时重启系统界面。`,
    { cancel: '好' });
}
function openState() {
  const d = derived();
  const rows = [
    ['focusEnabled', S.focusEnabled], ['customAodLayout', S.customAod], ['aodchange', S.aodchange],
    ['lyricSource', S.lyricSource], ['syncAdvanceMs', S.syncMs], ['appWhitelist', S.whitelistOn],
    ['textColorSource', S.textFromAlbum ? 'album' : 'manual'], ['textColorMode', S.textColorMode],
    ['preset', S.preset], ['textCustom', S.textCustom], ['background', S.bgType], ['bgCustom', S.bgCustom],
    ['monet', d.monet], ['monetBgOnly', d.monetBgOnly], ['textColorExtraction', d.textExtraction],
    ['colorMode', d.colorMode], ['extractedColorOpacity', S.opacity],
    ['lyricTextSize', S.sizeSp], ['lyricGravity', S.gravity], ['lyricMaxLines', S.line1],
    ['translationMaxLines', S.line2], ['multiLine', S.multiLine], ['multiLineHeight', S.mlHeight],
    ['multiLineLineSpacing', S.mlSpacing], ['multiLineTextSize', S.mlSize],
    ['multiLineShowTranslation', S.mlShowTrans], ['multiLineCurrentTranslationOnly', S.mlCurOnly],
    ['aodMultiLineOnly', S.aodOnly], ['swapLyricTranslation', S.swap], ['singleLineOnly', S.singleLine],
    ['customAodTextSize', S.aodSize], ['customAodWidth', S.aodWidth], ['customAodSongInfo', S.aodSongInfo],
    ['customAodTitleIcon', S.aodIcon], ['customAodTitleIconSize', S.aodIconSize],
    ['customAodGravity', S.aodGravity], ['customAodColorMode', S.aodColorMode]
  ];
  dialog('完整状态', rows.map(([k, v]) => `<div class="kv"><span>${k}</span><code>${v}</code></div>`).join(''), { cancel: '关闭' });
}

function resetStyle() {
  Object.assign(S, {
    textFromAlbum: false, textColorMode: 'white', preset: 0, bgType: 'default', colorMode: false, opacity: 100,
    sizeSp: 18, gravity: 'center', line1: 1, line2: 1, multiLine: false, mlHeight: 96, mlSpacing: 6, mlSize: 16,
    mlShowTrans: true, mlCurOnly: false, aodOnly: false, swap: false, singleLine: false,
    aodSize: 20, aodWidth: 90, aodSongInfo: 'all', aodLine1: 1, aodLine2: 1, aodGravity: 'center',
    aodColorMode: 'white', aodPreset: 0
  });
}

/* =============================================================
   事件
   ============================================================= */
contentEl.addEventListener('scroll', () => topbar.classList.toggle('scrolled', contentEl.scrollTop > 40));

/* 输入框：不重渲染，直接写状态 */
document.addEventListener('input', e => {
  const inp = e.target.closest('[data-input]');
  if (inp) S[inp.dataset.input] = inp.value;
});

document.addEventListener('click', e => {
  const el = e.target.closest('[data-act]');
  if (!el) return;
  const [cmd, arg, arg2] = el.dataset.act.split(':');

  switch (cmd) {
    case 'w':
      if (arg === 'prev' && S.wStep > 0) S.wStep--;
      if (arg === 'next') {
        if (S.wStep < 2) S.wStep++;
        else S.welcomed = true;
      }
      render(); return;
    case 'tab': S.tab = arg; S.sub = null; contentEl.scrollTop = 0; render(); return;
    case 'sub': S.sub = arg; render(); return;
    case 'back': S.sub = null; render(); return;
    case 'mode': setMode(arg); render(); return;
    case 'toggle': S[arg] = !S[arg]; render(); return;
    case 'set': {
      const cur = S[arg];
      let v = arg2;
      if (cur === true || cur === false) v = arg2 === 'true';
      else if (typeof cur === 'number') v = Number(arg2);
      S[arg] = v;
      render(); return;
    }
    case 'preset':
      if (arg === 'text') { S.preset = +arg2; S.textColorMode = 'preset'; }
      else { S.aodPreset = +arg2; S.aodColorMode = 'preset'; }
      render(); return;
    case 'pick': openPicker(arg); return;
    case 'perm': {
      if (!S.perms[arg] && arg === 'notif') {
        dialog('需要通知访问权限', '用于监听音乐 App 的通知，获取当前播放的歌曲与进度。', {
          cancel: '取消', confirm: '去授权', onConfirm: () => { S.perms.notif = true; render(); }
        });
        return;
      }
      if (!S.perms[arg] && arg === 'post') {
        dialog('需要发送通知权限', '用于前台服务保活，以及向系统发送焦点歌词通知。', {
          cancel: '取消', confirm: '去允许', onConfirm: () => { S.perms.post = true; render(); }
        });
        return;
      }
      S.perms[arg] = !S.perms[arg];
      render(); return;
    }
    case 'src': S.lyricSource = arg; render(); return;
    case 'wl':
      if (arg === 'del') S.whitelist = S.whitelist.filter(n => n !== arg2);
      render(); return;
    case 'act': return actCommand(arg);
    case 'dialog': return dialogCommand(arg);
  }
});

function actCommand(a) {
  if (a === 'pickFolder') { S.localDir = '/Music/LyricFocus'; render(); }
  if (a === 'resetFolder') { S.localDir = '/Download/lyrics'; render(); }
  if (a === 'clearLyricon') { S.lyriconCache = 0; render(); }
  if (a === 'clearAi') { S.aiTokens = 0; render(); }
  if (a === 'testAi') {
    S.aiConnect = '检测中…'; render();
    setTimeout(() => { S.aiConnect = '连通正常 · 238ms'; render(); }, 900);
  }
  if (a === 'resetWl') { S.whitelist = ['网易云音乐', 'QQ 音乐', 'Apple Music', '酷狗音乐', '汽水音乐', 'Spotify']; render(); }
  if (a === 'noop') return;
}

function dialogCommand(d) {
  switch (d) {
    case 'usage': return openUsage();
    case 'restart':
      return dialog('重启系统界面？', '屏幕可能短暂黑屏或闪烁，需要 Root 权限。', {
        cancel: '取消', confirm: '重启', onConfirm: () => {}
      });
    case 'update': return openUpdate();
    case 'sysreq': return openSysreq();
    case 'credits': return openCredits();
    case 'mit': return openMit();
    case 'email': return openEmail();
    case 'link': return openLinkDialog();
    case 'logs': return openLogs(0);
    case 'appPicker': return openAppPicker();
    case 'addPackage': return openAddPackage();
    case 'colorText': return openColorPicker('text');
    case 'colorBg': return openColorPicker('bg');
    case 'colorAod': return openColorPicker('aod');
    case 'mapping': return openMapping();
    case 'state': return openState();
    case 'reset':
      return dialog('恢复默认样式？', '只还原样式页里的设置，不影响播放方式、歌词源与权限。', {
        cancel: '取消', confirm: '恢复', danger: true,
        onConfirm: () => { resetStyle(); render(); }
      });
    case 'replay':
      return dialog('重新播放欢迎引导？', '会回到首次启动的三步引导。', {
        cancel: '取消', confirm: '开始', onConfirm: () => {
          S.welcomed = false; S.wStep = 0; S.tab = 'home'; S.sub = null;
          render();
        }
      });
  }
}

/* =============================================================
   主题 & 启动
   ============================================================= */
function applyTheme() {
  const dark = S.theme === 'dark' || (S.theme === 'auto' && matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
}
matchMedia('(prefers-color-scheme: dark)').addEventListener('change', applyTheme);
applyTheme();
render();
