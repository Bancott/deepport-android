// 消息列表渲染：与官方网页同样的结构（用户气泡 + 回答 + 思考 + 来源 + 动作条）
(function () {
  var messages = []
  var stickToBottom = true
  var pendingFullRender = false
  var generating = false
  var L = {
    lang: 'zh-CN',
    thinking: '正在思考',
    stopped: '已停止',
    thoughtSeconds: '已思考（用时 %d 秒）',
    continue: '继续生成',
    truncated: '回答达到长度上限，已截断',
    copy: '复制',
    copied: '已复制',
    attachment: '附件',
    backToBottom: '回到底部',
    networkRetry: '请检查网络后重试',
    expandPrompt: '展开提示词',
    collapsePrompt: '收起提示词',
    sourceCount: '%d 个网页',
    sessionTokens: ' · 本会话 %s',
  }

  window.setLocale = function (locale) {
    if (!locale) return
    L = Object.assign({}, L, locale)
    document.documentElement.lang = L.lang || 'zh-CN'
    var jump = document.getElementById('jumpBottom')
    if (jump) jump.setAttribute('aria-label', L.backToBottom)
  }

  /** 官方 ReadingBars 的单根条：height/y 同一套 spline、同一个 begin，逐帧严格同步。
      官方是 2 宽 / 2 间距，这里收细到 1.8 / 2.2，配合 18px 画框更精致 */
  function readingBar(x, begin) {
    var spline = '0.42 0 0.58 1;0.42 0 0.58 1'
    return (
      '<rect x="' + x + '" y="1" width="1.8" height="14" rx="0.9">' +
      '<animate attributeName="height" values="14;4;14" keyTimes="0;0.5;1" calcMode="spline"' +
      ' keySplines="' + spline + '" dur="1.6s" begin="' + begin + '" repeatCount="indefinite"/>' +
      '<animate attributeName="y" values="1;6;1" keyTimes="0;0.5;1" calcMode="spline"' +
      ' keySplines="' + spline + '" dur="1.6s" begin="' + begin + '" repeatCount="indefinite"/>' +
      '</rect>'
    )
  }

  var ICONS = {
  search: '<svg viewBox="0 0 16 16" fill="none"><path d="M11.748 6.7028C11.748 3.90104 9.47653 1.62976 6.6748 1.62956C3.87291 1.62956 1.60156 3.90091 1.60156 6.7028C1.60176 9.50453 3.87304 11.776 6.6748 11.776C9.47641 11.7759 11.7479 9.50441 11.748 6.7028ZM13.0479 6.7028C13.0477 10.2224 10.1944 13.0757 6.6748 13.0759C3.15507 13.0759 0.300977 10.2225 0.300781 6.7028C0.300781 3.18294 3.15494 0.328781 6.6748 0.328781C10.1945 0.328977 13.0479 3.18307 13.0479 6.7028Z" fill="currentColor"/><path d="M15.6991 14.7513L14.7792 15.6712L11.3974 12.2894L12.3173 11.3694L15.6991 14.7513Z" fill="currentColor"/></svg>',
  browse: '<svg viewBox="0 0 16 16" fill="none"><path d="M11.2426 4.80473V6.10551H4.75819V4.80473H11.2426Z" fill="currentColor"/><path d="M9.40858 7.84478V9.14557H4.75819V7.84478H9.40858Z" fill="currentColor"/><path d="M9.23438 0.546389C10.1941 0.546389 10.9683 0.544914 11.5859 0.611819C12.2161 0.680096 12.7634 0.825745 13.2393 1.17139C13.5172 1.3733 13.7619 1.61812 13.9639 1.896C14.3096 2.37183 14.4551 2.91922 14.5234 3.54932C14.5903 4.16686 14.5889 4.94133 14.5889 5.90088V10.0981C14.5889 11.0576 14.5903 11.8321 14.5234 12.4497C14.4552 13.0798 14.3094 13.6272 13.9639 14.103C13.7619 14.381 13.5172 14.6257 13.2393 14.8276C12.7633 15.1734 12.2163 15.3189 11.5859 15.3872C10.9683 15.4541 10.1942 15.4536 9.23438 15.4536H6.76563C5.80591 15.4536 5.03168 15.4541 4.41407 15.3872C3.78385 15.3189 3.23665 15.1734 2.76074 14.8276C2.48291 14.6257 2.23802 14.3809 2.03614 14.103C1.69066 13.6272 1.54483 13.0798 1.47657 12.4497C1.40973 11.8321 1.41114 11.0576 1.41114 10.0981V5.90088C1.41113 4.94132 1.40966 4.16686 1.47657 3.54932C1.54488 2.91921 1.69042 2.37184 2.03614 1.896C2.2381 1.61807 2.4828 1.37333 2.76074 1.17139C3.23665 0.825682 3.78386 0.680109 4.41407 0.611819C5.03168 0.544905 5.80591 0.546389 6.76563 0.546389H9.23438ZM6.76563 1.896C5.77586 1.896 5.0876 1.89738 4.55957 1.95459C4.0443 2.01043 3.76214 2.11349 3.55469 2.26416C3.39135 2.38284 3.24761 2.52662 3.12891 2.68994C2.97821 2.89736 2.8752 3.17967 2.81934 3.69483C2.76214 4.22279 2.76075 4.91131 2.76074 5.90088V10.0981C2.76074 11.0876 2.76221 11.7762 2.81934 12.3042C2.87516 12.8194 2.97829 13.1026 3.12891 13.3101C3.24754 13.4733 3.39147 13.6172 3.55469 13.7358C3.76213 13.8865 4.04438 13.9896 4.55957 14.0454C5.0876 14.1026 5.77586 14.103 6.76563 14.103H9.23438C10.2242 14.103 10.9124 14.1026 11.4404 14.0454C11.9556 13.9896 12.2379 13.8865 12.4453 13.7358C12.6086 13.6172 12.7525 13.4733 12.8711 13.3101C13.0217 13.1026 13.1248 12.8195 13.1807 12.3042C13.2378 11.7762 13.2393 11.0876 13.2393 10.0981V5.90088C13.2393 4.91131 13.2379 4.22279 13.1807 3.69483C13.1248 3.17969 13.0218 2.89736 12.8711 2.68994C12.7524 2.52667 12.6086 2.38281 12.4453 2.26416C12.2379 2.11355 11.9556 2.01041 11.4404 1.95459C10.9124 1.8974 10.2241 1.896 9.23438 1.896H6.76563Z" fill="currentColor"/></svg>',
  searchWarn: '<svg viewBox="0 0 16 16" fill="none"><path d="M15.683 14.7514L14.763 15.6713L11.3812 12.2895L12.3011 11.3695L15.683 14.7514Z" fill="currentColor"/><path d="M9.26526 12.5172C8.46932 12.8746 7.58782 13.0757 6.65881 13.0758C5.72972 13.0758 4.84747 12.8756 4.05139 12.5181L4.70471 11.3853C5.30616 11.6366 5.96625 11.776 6.65881 11.776C7.3511 11.7759 8.01067 11.6365 8.61194 11.3853L9.26526 12.5172ZM1.62854 7.3531C1.80466 8.72851 2.53029 9.93116 3.57971 10.734L2.92542 11.8668C1.49134 10.8285 0.505229 9.20914 0.317017 7.3531H1.62854ZM12.9987 7.3531C12.8104 9.20937 11.8245 10.8285 10.3903 11.8668L9.73694 10.734C10.7865 9.93115 11.5129 8.72861 11.6891 7.3531H12.9987ZM10.3903 1.53767C11.8246 2.57611 12.8104 4.1959 12.9987 6.05232H11.6891C11.5129 4.6766 10.7869 3.47321 9.73694 2.67049L10.3903 1.53767ZM3.57971 2.67049C2.52998 3.4732 1.8047 4.67669 1.62854 6.05232H0.317017C0.505244 4.19613 1.49119 2.57614 2.92542 1.53767L3.57971 2.67049ZM6.65881 0.32869C7.58761 0.328776 8.46946 0.528969 9.26526 0.886307L8.61096 2.0201C8.00995 1.7692 7.35073 1.62955 6.65881 1.62947C5.96675 1.62947 5.30679 1.76821 4.70569 2.01912L4.05139 0.886307C4.84743 0.528886 5.72979 0.32869 6.65881 0.32869Z" fill="currentColor"/></svg>',
  browseWarn: '<svg viewBox="0 0 16 16" fill="none"><path d="M1.3252 3.75391C1.3252 1.99831 2.74831 0.575195 4.50391 0.575195V1.9248C3.4939 1.9248 2.6748 2.7439 2.6748 3.75391V4.58789H1.3252V3.75391Z" fill="currentColor"/><path d="M1.3252 12.2461C1.3252 14.0017 2.74831 15.4248 4.50391 15.4248V14.0752C3.4939 14.0752 2.6748 13.2561 2.6748 12.2461V11.4121H1.3252V12.2461Z" fill="currentColor"/><path d="M14.6748 3.75391C14.6748 1.99831 13.2517 0.575195 11.4961 0.575195V1.9248C12.5061 1.9248 13.3252 2.7439 13.3252 3.75391V4.58789H14.6748V3.75391Z" fill="currentColor"/><path d="M14.6748 12.2461C14.6748 14.0017 13.2517 15.4248 11.4961 15.4248V14.0752C12.5061 14.0752 13.3252 13.2561 13.3252 12.2461V11.4121H14.6748V12.2461Z" fill="currentColor"/><path d="M9.78125 0.575195V1.9248H6.21875V0.575195H9.78125Z" fill="currentColor"/><path d="M9.78125 14.0752V15.4248H6.21875V14.0752H9.78125Z" fill="currentColor"/><path d="M13.3252 6.45602H14.6748V9.4111H13.3252V6.45602Z" fill="currentColor"/><path d="M1.3252 6.45602H2.6748L2.6748 9.4111H1.3252L1.3252 6.45602Z" fill="currentColor"/><path d="M11.2421 5.05475V6.35553H4.75769V5.05475H11.2421Z" fill="currentColor"/><path d="M9.40808 8.09479V9.39557H4.75769V8.09479H9.40808Z" fill="currentColor"/></svg>',
  rightUp: '<svg class="pg-arrow" viewBox="0 0 8 16" fill="none"><path d="M6.54199 8.62824C6.54199 8.44193 6.54146 8.28829 6.53906 8.15851L1.11719 13.5814L0.728516 13.1927L0.339844 12.803L5.76172 7.38019C5.63201 7.3778 5.47812 7.37824 5.29199 7.37824H1.43555V6.27863H5.29199C5.65471 6.27863 5.97167 6.27814 6.22852 6.30597C6.49541 6.33493 6.76232 6.3998 7.00293 6.57452C7.13452 6.67013 7.25108 6.78571 7.34668 6.9173C7.52157 7.15808 7.5863 7.4256 7.61523 7.69269C7.64305 7.94948 7.64258 8.26562 7.64258 8.62824V12.4857H6.54199V8.62824Z" fill="currentColor"/></svg>',
  usage: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">' +'<path d="M16.3,5.62C16.301,6.12 16.01,6.613 15.457,7.046C14.904,7.48 14.109,7.84 13.151,8.091C12.193,8.341 11.107,8.473 10.001,8.473C8.895,8.473 7.808,8.341 6.85,8.091C5.892,7.841 5.096,7.48 4.543,7.047C3.99,6.613 3.698,6.121 3.698,5.62C3.698,5.119 3.99,4.627 4.543,4.193C5.096,3.759 5.892,3.399 6.85,3.148C7.808,2.898 8.895,2.766 10.001,2.766C11.107,2.766 12.193,2.898 13.151,3.149C14.109,3.399 14.904,3.759 15.457,4.193C16.01,4.627 16.301,5.119 16.3,5.62Z"/>' +'<path d="M3.7,5.594V13.974"/><path d="M16.3,5.594V13.974"/>' +'<path d="M3.7,9.805C3.7,10.636 4.364,11.432 5.545,12.02C6.727,12.607 8.329,12.937 10,12.937C11.671,12.937 13.274,12.607 14.455,12.02C15.636,11.432 16.3,10.636 16.3,9.805"/>' +'<path d="M3.7,13.974C3.7,14.838 4.364,15.668 5.545,16.279C6.727,16.89 8.329,17.234 10,17.234C11.671,17.234 13.274,16.89 14.455,16.279C15.636,15.668 16.3,14.838 16.3,13.974"/></svg>',
    copy: '<i class="copy-glyph"></i>',
    // 朗读按钮两态：空闲 = 官方轮廓喇叭；朗读中换四根竖条（官方 ReadingBars 参数）。
    // 竖条高度 14→4→14、1.6s 一轮、相邻条错开 0.4s，SMIL 同时改 height/y，圆角不变形。
    speaker:
      '<svg class="spk" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">' +
      '<path d="M12.441,2.426L12.617,2.457L12.771,2.503C12.87,2.54 12.966,2.588 13.056,2.646L13.186,2.741L13.315,2.864C13.588,3.161 13.657,3.527 13.685,3.756C13.717,4.032 13.716,4.38 13.716,4.733V19.397C13.716,19.728 13.717,20.06 13.686,20.325C13.654,20.583 13.571,21.003 13.21,21.311C13.051,21.447 12.865,21.546 12.664,21.603C12.207,21.732 11.811,21.57 11.579,21.453C11.341,21.332 11.066,21.146 10.79,20.962L5.62,17.516H4.658C4.303,17.516 3.965,17.517 3.685,17.487C3.388,17.455 3.051,17.378 2.741,17.153C2.58,17.036 2.438,16.894 2.321,16.733C2.096,16.423 2.02,16.086 1.987,15.79C1.957,15.51 1.958,15.171 1.958,14.816V9.185C1.958,8.83 1.957,8.491 1.987,8.212C2.019,7.915 2.096,7.578 2.321,7.268L2.414,7.151C2.511,7.038 2.62,6.935 2.741,6.847L2.859,6.77C3.136,6.604 3.425,6.542 3.685,6.514C3.965,6.484 4.303,6.485 4.658,6.485H6.361L10.705,3.227C10.987,3.015 11.265,2.805 11.505,2.667C11.705,2.551 12.039,2.386 12.441,2.426ZM11.785,4.668L7.202,8.105L6.962,8.285H4.658C4.263,8.285 4.039,8.286 3.879,8.303C3.837,8.308 3.809,8.314 3.791,8.318C3.787,8.336 3.782,8.364 3.777,8.405C3.76,8.565 3.759,8.79 3.759,9.185V14.816C3.759,15.211 3.76,15.435 3.777,15.595C3.782,15.636 3.787,15.664 3.791,15.682C3.809,15.686 3.837,15.693 3.879,15.698C4.039,15.715 4.263,15.716 4.658,15.716H6.165L6.392,15.867L11.789,19.465C11.833,19.495 11.875,19.521 11.914,19.547C11.914,19.5 11.916,19.45 11.916,19.397V4.733C11.916,4.676 11.914,4.622 11.914,4.571C11.873,4.601 11.831,4.634 11.785,4.668Z"/>' +
      '<path d="M19.144,5.002C23.008,8.866 23.008,15.133 19.144,18.998L17.87,17.724C21.032,14.562 21.032,9.437 17.87,6.275L19.144,5.002Z"/>' +
      '<path d="M16.207,7.938C18.45,10.181 18.45,13.819 16.207,16.062L14.934,14.789C16.474,13.248 16.474,10.752 14.934,9.212L16.207,7.938Z"/>' +
      '</svg>' +
      '<svg class="bars" viewBox="0 0 16 16" fill="currentColor" aria-hidden="true">' +
      readingBar(1.1, '0s') + readingBar(5.1, '-1.2s') +
      readingBar(9.1, '-0.8s') + readingBar(13.1, '-0.4s') +
      '</svg>',
    think: '<svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M8.00192 6.64454C8.75026 6.64454 9.35732 7.25169 9.35739 8.00001C9.35739 8.74838 8.7503 9.35548 8.00192 9.35548C7.25367 9.35533 6.64743 8.74829 6.64743 8.00001C6.6475 7.25178 7.25371 6.64468 8.00192 6.64454Z" fill="currentColor"/><path fill-rule="evenodd" clip-rule="evenodd" d="M9.97165 1.29981C11.5853 0.718916 13.271 0.642197 14.3144 1.68555C15.3577 2.72902 15.2811 4.41466 14.7002 6.02833C14.4707 6.66561 14.1504 7.32937 13.75 8.00001C14.1504 8.67062 14.4707 9.33444 14.7002 9.97169C15.2811 11.5854 15.3578 13.271 14.3144 14.3145C13.271 15.3579 11.5854 15.2811 9.97165 14.7002C9.3344 14.4708 8.67059 14.1505 7.99997 13.75C7.32933 14.1505 6.66558 14.4708 6.02829 14.7002C4.41461 15.2811 2.72899 15.3578 1.68552 14.3145C0.642155 13.271 0.71887 11.5854 1.29977 9.97169C1.52915 9.33454 1.84865 8.67049 2.24899 8.00001C1.84866 7.32953 1.52915 6.66544 1.29977 6.02833C0.718852 4.41459 0.64207 2.729 1.68552 1.68555C2.72897 0.642112 4.41456 0.718887 6.02829 1.29981C6.66541 1.52918 7.32949 1.8487 7.99997 2.24903C8.67045 1.84869 9.33451 1.52919 9.97165 1.29981ZM12.9404 9.2129C12.4391 9.893 11.8616 10.5681 11.2148 11.2149C10.568 11.8616 9.89296 12.4391 9.21286 12.9404C9.62532 13.1579 10.0271 13.338 10.4121 13.4766C11.9146 14.0174 12.9172 13.8738 13.3955 13.3955C13.8737 12.9173 14.0174 11.9146 13.4765 10.4121C13.3379 10.0271 13.1578 9.62535 12.9404 9.2129ZM3.05856 9.2129C2.84121 9.62523 2.66197 10.0272 2.52341 10.4121C1.98252 11.9146 2.12627 12.9172 2.60446 13.3955C3.08278 13.8737 4.08544 14.0174 5.58786 13.4766C5.97264 13.338 6.37389 13.1577 6.7861 12.9404C6.10624 12.4393 5.43168 11.8614 4.78513 11.2149C4.13823 10.5679 3.55992 9.89313 3.05856 9.2129ZM7.99899 3.792C7.23179 4.31419 6.45306 4.95512 5.70407 5.70411C4.95509 6.45309 4.31415 7.23184 3.79196 7.99903C4.3143 8.76666 4.95471 9.54653 5.70407 10.2959C6.45309 11.0449 7.23271 11.6848 7.99997 12.207C8.76725 11.6848 9.54683 11.0449 10.2959 10.2959C11.0449 9.54686 11.6848 8.76729 12.207 8.00001C11.6848 7.23275 11.0449 6.45312 10.2959 5.70411C9.5465 4.95475 8.76662 4.31434 7.99899 3.792ZM5.58786 2.52344C4.08533 1.98255 3.08272 2.12625 2.60446 2.6045C2.12621 3.08275 1.98252 4.08536 2.52341 5.5879C2.66189 5.97253 2.8414 6.37409 3.05856 6.78614C3.55983 6.10611 4.1384 5.43189 4.78513 4.78516C5.43186 4.13843 6.10606 3.55987 6.7861 3.0586C6.37405 2.84144 5.97249 2.66192 5.58786 2.52344ZM13.3955 2.6045C12.9172 2.12631 11.9146 1.98257 10.4121 2.52344C10.0272 2.66201 9.62519 2.84125 9.21286 3.0586C9.8931 3.55996 10.5679 4.13827 11.2148 4.78516C11.8614 5.43172 12.4392 6.10627 12.9404 6.78614C13.1577 6.37393 13.338 5.97267 13.4765 5.5879C14.0174 4.08549 13.8736 3.08281 13.3955 2.6045Z" fill="currentColor"/></svg>',
    copy16: '<svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M6.14929 4.02032C7.11197 4.02032 7.87983 4.02016 8.49597 4.07598C9.12128 4.13269 9.65792 4.25188 10.1415 4.53106C10.7202 4.8653 11.2008 5.3459 11.535 5.92462C11.8142 6.40818 11.9334 6.94481 11.9901 7.57012C12.0459 8.18625 12.0458 8.95419 12.0458 9.9168C12.0458 10.8795 12.0459 11.6473 11.9901 12.2635C11.9334 12.8888 11.8142 13.4254 11.535 13.909C11.2008 14.4877 10.7202 14.9683 10.1415 15.3025C9.65792 15.5817 9.12128 15.7009 8.49597 15.7576C7.87984 15.8134 7.11196 15.8133 6.14929 15.8133C5.18667 15.8133 4.41874 15.8134 3.80261 15.7576C3.1773 15.7009 2.64067 15.5817 2.1571 15.3025C1.5784 14.9683 1.09778 14.4877 0.76355 13.909C0.484366 13.4254 0.365184 12.8888 0.308472 12.2635C0.252649 11.6473 0.252808 10.8795 0.252808 9.9168C0.252808 8.95418 0.252664 8.18625 0.308472 7.57012C0.365184 6.94481 0.484366 6.40818 0.76355 5.92462C1.09777 5.34589 1.57839 4.86529 2.1571 4.53106C2.64067 4.25188 3.1773 4.13269 3.80261 4.07598C4.41874 4.02017 5.18666 4.02032 6.14929 4.02032ZM6.14929 5.37774C5.16181 5.37774 4.46634 5.37761 3.92566 5.42657C3.39434 5.47472 3.07859 5.56574 2.83582 5.70587C2.4632 5.92106 2.15354 6.2307 1.93835 6.60333C1.79823 6.8461 1.70721 7.16185 1.65906 7.69317C1.6101 8.23385 1.61023 8.92933 1.61023 9.9168C1.61023 10.9043 1.61009 11.5998 1.65906 12.1404C1.70721 12.6717 1.79823 12.9875 1.93835 13.2303C2.15356 13.6029 2.46321 13.9126 2.83582 14.1277C3.07859 14.2679 3.39434 14.3589 3.92566 14.407C4.46634 14.456 5.16182 14.4559 6.14929 14.4559C7.13682 14.4559 7.83224 14.456 8.37292 14.407C8.90425 14.3589 9.21999 14.2679 9.46277 14.1277C9.83535 13.9126 10.145 13.6029 10.3602 13.2303C10.5004 12.9875 10.5914 12.6717 10.6395 12.1404C10.6885 11.5998 10.6884 10.9043 10.6884 9.9168C10.6884 8.92934 10.6885 8.23384 10.6395 7.69317C10.5914 7.16185 10.5004 6.8461 10.3602 6.60333C10.1451 6.23071 9.83536 5.92107 9.46277 5.70587C9.21999 5.56574 8.90424 5.47472 8.37292 5.42657C7.83224 5.3776 7.13682 5.37774 6.14929 5.37774ZM9.80164 0.367975C10.7638 0.367975 11.5314 0.36788 12.1473 0.423639C12.7726 0.480307 13.3093 0.598759 13.7928 0.877741C14.3717 1.21192 14.8521 1.69355 15.1864 2.27227C15.4655 2.75574 15.5857 3.29164 15.6425 3.9168C15.6983 4.53301 15.6971 5.3016 15.6971 6.26446V7.82989C15.6971 8.29264 15.6989 8.58993 15.6649 8.84844C15.4668 10.3525 14.401 11.5738 12.9833 11.9988V10.5467C13.6973 10.1903 14.2105 9.49662 14.3192 8.67169C14.3387 8.52347 14.3407 8.3358 14.3407 7.82989V6.26446C14.3407 5.27706 14.3398 4.58149 14.2909 4.04083C14.2428 3.50968 14.1526 3.19372 14.0126 2.95098C13.7974 2.57849 13.4876 2.26869 13.1151 2.05352C12.8724 1.91347 12.5564 1.82237 12.0253 1.77423C11.4847 1.72528 10.7888 1.7254 9.80164 1.7254H7.71472C6.7562 1.72558 5.92665 2.27697 5.52332 3.07891H4.07019C4.54221 1.51132 5.9932 0.368186 7.71472 0.367975H9.80164Z" fill="currentColor"/></svg>',
    expand16: '<svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M9.5 2.75H13.25V6.5"/><path d="M2.75 9.5V13.25H6.5"/><path d="M13.25 2.75L8.6 7.4"/><path d="M2.75 13.25L7.4 8.6"/></svg>',
    back16: '<svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M9.75 3.25L5 8L9.75 12.75"/></svg>',
    check16: '<svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M15.0498 3.92579L8.49512 12.3818C8.25774 12.6881 8.04517 12.9645 7.84668 13.1689C7.63957 13.3823 7.38732 13.5841 7.04492 13.6719C6.86373 13.7183 6.6757 13.7346 6.48926 13.7197C6.13666 13.6915 5.8528 13.5355 5.6123 13.3604C5.38201 13.1926 5.12573 12.9567 4.83984 12.6953L1.03125 9.21289L1.96875 8.1875L5.77734 11.6699C6.08684 11.9529 6.27773 12.1249 6.43066 12.2363C6.50183 12.2882 6.54699 12.3135 6.57324 12.3252C6.58525 12.3305 6.59269 12.3322 6.5957 12.333C6.59802 12.3336 6.59961 12.334 6.59961 12.334C6.63317 12.3367 6.66758 12.3335 6.7002 12.3252C6.7002 12.3252 6.70211 12.3251 6.7041 12.3242C6.70698 12.3229 6.71348 12.319 6.72461 12.3115C6.74849 12.2956 6.78843 12.2642 6.84961 12.2012C6.98138 12.0654 7.13957 11.8628 7.39648 11.5313L13.9502 3.07422L15.0498 3.92579Z" fill="currentColor"/></svg>',
    chev14: '<svg viewBox="0 0 14 14" fill="none" aria-hidden="true"><path d="M11.8486 5.5L11.4238 5.92383L8.69727 8.65137C8.44157 8.90706 8.21562 9.13382 8.01172 9.29785C7.79912 9.46883 7.55595 9.61756 7.25 9.66602C7.08435 9.69222 6.91565 9.69222 6.75 9.66602C6.44405 9.61756 6.20088 9.46883 5.98828 9.29785C5.78438 9.13382 5.55843 8.90706 5.30273 8.65137L2.57617 5.92383L2.15137 5.5L3 4.65137L3.42383 5.07617L6.15137 7.80273C6.42595 8.07732 6.59876 8.24849 6.74023 8.3623C6.87291 8.46904 6.92272 8.47813 6.9375 8.48047C6.97895 8.48703 7.02105 8.48703 7.0625 8.48047C7.07728 8.47813 7.12709 8.46904 7.25977 8.3623C7.40124 8.24849 7.57405 8.07732 7.84863 7.80273L10.5762 5.07617L11 4.65137L11.8486 5.5Z" fill="currentColor"/></svg>',
    link14: '<svg viewBox="0 0 14 14" fill="none" aria-hidden="true"><path d="M3.2131 7.12714L4.44639 5.89384L5.22393 6.67138L3.99064 7.90468C3.40952 8.4858 3.40952 9.42831 3.99064 10.0094C4.57176 10.5905 5.51428 10.5905 6.09539 10.0094L7.32868 8.77613L8.10622 9.55367L6.87293 10.787C5.86224 11.7977 4.2238 11.7976 3.2131 10.787C2.2024 9.77627 2.2024 8.13783 3.2131 7.12714Z" fill="currentColor"/><path d="M7.12707 3.21304L5.89378 4.44633L6.67132 5.22387L7.90462 3.99058C8.48574 3.40946 9.42824 3.40946 10.0094 3.99058C10.5905 4.5717 10.5905 5.51421 10.0094 6.09533L8.77607 7.32862L9.55361 8.10616L10.7869 6.87287C11.7976 5.86218 11.7976 4.22374 10.7869 3.21304C9.77621 2.20234 8.13777 2.20234 7.12707 3.21304Z" fill="currentColor"/><path d="M8.79388 5.98339L5.98341 8.79387L5.20587 8.01633L8.01634 5.20585L8.79388 5.98339Z" fill="currentColor"/></svg>',
    // 原生 ic_share_outline_20（官方 2.8.0 提取的实心箭头），不是自绘的方框+上箭头
    share: '<svg viewBox="0 0 20 20" fill="currentColor"><path d="M9.741,2.914C9.742,2.111 10.659,1.693 11.262,2.153L11.377,2.257L17.909,9.068C18.41,9.59 18.41,10.415 17.909,10.937L11.377,17.744C10.785,18.361 9.741,17.941 9.741,17.086V13.284C8.646,13.337 6.167,13.827 3.01,16.759C2.776,16.975 2.46,17.01 2.208,16.914C1.948,16.813 1.714,16.551 1.715,16.193L1.724,15.791C1.802,13.758 2.409,11.388 3.703,9.462C4.991,7.544 6.972,6.06 9.741,5.832V2.914ZM11.241,6.53C11.241,6.973 10.879,7.3 10.473,7.301C7.898,7.307 6.117,8.56 4.948,10.299C4.106,11.553 3.591,13.055 3.359,14.493C7.312,11.425 10.191,11.754 10.602,11.823C11.06,11.9 11.241,12.303 11.241,12.582V15.719L16.728,10.002L11.241,4.281V6.53Z"/></svg>',
    refresh: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M20 12a8 8 0 1 1-2.4-5.7"/><path d="M20 4v4.5h-4.5" stroke-linecap="round" stroke-linejoin="round"/></svg>',
    file: '<svg viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4"><path d="M5 2.5h6l4 4V17.5H5z" stroke-linejoin="round"/><path d="M11 2.5v4h4" stroke-linejoin="round"/><path d="M7.25 10h5.5M7.25 12.75h5.5" stroke-linecap="round"/></svg>',
    left: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M14.5 6l-6 6 6 6" stroke-linecap="round" stroke-linejoin="round"/></svg>',
    right: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M9.5 6l6 6-6 6" stroke-linecap="round" stroke-linejoin="round"/></svg>',
    down: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M6 9.5l6 6 6-6" stroke-linecap="round" stroke-linejoin="round"/></svg>',
  }

  function escapeHtml(s) {
    return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]
    })
  }

  function fmt(n) {
    if (!n) return '0'
    if (n < 1000) return String(n)
    if (n < 10000) return (n / 1000).toFixed(1) + 'k'
    return Math.round(n / 1000) + 'k'
  }

  /** 思考链要素：搜索 / 浏览网页（对齐官方 chat-demo 的时间线条目） */
  /** 站点图标：优先用接口给的 site_icon，缺失时退回域名下的 favicon */
  function siteIconOf(item) {
    if (!item) return ''
    if (item.siteIcon) return item.siteIcon
    var url = item.url || ''
    var host = ''
    try { host = new URL(url).hostname } catch (e) { host = '' }
    return host ? 'https://' + host + '/favicon.ico' : ''
  }

  function stepsHtml(m) {
    if (!m.steps || !m.steps.length) return ''
    var items = m.steps
      .map(function (s, index) {
        var last = index === m.steps.length - 1
        var cls = 'tl-item' + (last ? ' last' : '')

        // 思考片段：左侧圆点 + markdown
        if (s.type === 'thinking') {
          var body = s.text || ''
          if (!body) return ''
          return (
            '<div class="' + cls + ' tl-think">' +
            '<span class="tl-dot"><i class="' + (s.status === 'wip' ? '' : 'off') + '"></i></span>' +
            '<div class="tl-md ds-markdown">' +
            (window.DP ? DP.renderMarkdown(body) : escapeHtml(body)) +
            '</div></div>'
          )
        }

        var n = s.count || 0
        var wip = s.status === 'wip'
        var failed = s.status === 'failed'
        var list = s.items || []
        var queries = s.queries || []

        // 搜索：进行中显示搜索词，完成后显示「搜索到 N 个网页」+ 站点图标
        if (s.type === 'search') {
          // 空搜索（无结果、无来源）通常是历史残留，不再占一行
          if (!wip && !failed && n === 0 && !list.length) return ''
          var label
          if (wip) label = queries.length ? '正在搜索「' + queries[0] + '」' : '正在搜索…'
          else if (failed) label = '搜索失败'
          else if (n > 0) label = '搜索到 ' + n + ' 个网页'
          else label = '未找到相关网页'
          var thumbs = ''
          var top = Math.min(3, list.length)
          for (var i = 0; i < top; i++) {
            var icon = siteIconOf(list[i])
            thumbs +=
              '<span class="src-logo">' + ICONS.link14 +
              (icon ? '<img src="' + escapeHtml(icon) + '" alt="" onerror="this.remove()">' : '') +
              '</span>'
          }
          var clickable = !wip && list.length > 0
          return (
            '<div class="' + cls + ' tl-line' + (wip ? ' wip' : '') + (clickable ? ' clickable' : '') + '"' +
            (clickable ? ' data-action="sources" role="button"' : '') + '>' +
            '<span class="tl-ico">' + (failed ? ICONS.searchWarn : ICONS.search) + '</span>' +
            '<span class="tl-text">' + escapeHtml(label) + '</span>' +
            (thumbs ? '<span class="tl-sites">' + thumbs + '</span>' : '') +
            '</div>'
          )
        }

        // 页内查找
        if (s.type === 'find') {
          var pat = queries[0] || ''
          var flabel = wip ? '正在查找「' + pat + '」' : n > 0 ? '查找 ' + n + ' 处' : '未找到匹配'
          return (
            '<div class="' + cls + ' tl-line' + (wip ? ' wip' : '') + '">' +
            '<span class="tl-ico">' + ICONS.search + '</span>' +
            '<span class="tl-text">' + escapeHtml(flabel) + '</span></div>'
          )
        }

        // 阅读链接：只在进行中显示（与官方一致）
        if (s.type === 'read_link') {
          if (!wip) return ''
          return (
            '<div class="' + cls + ' tl-line wip">' +
            '<span class="tl-ico">' + ICONS.browse + '</span>' +
            '<span class="tl-text">正在阅读链接…</span></div>'
          )
        }

        // 浏览网页：合并后的「浏览 N 个页面」+ 页面列表
        var allFailed = list.length > 0 && list.every(function (p) { return p.status === 'failed' })
        var openLabel = wip
          ? '正在浏览网页…'
          : allFailed
          ? '浏览网页失败'
          : n > 0
          ? '浏览 ' + n + ' 个页面'
          : '浏览网页失败'
        var pages = ''
        if (list.length) {
          pages =
            '<ul class="tl-pages">' +
            list
              .slice(0, 5)
              .map(function (page) {
                return (
                  '<li><a href="' + escapeHtml(page.url) + '" target="_blank" rel="noreferrer">' +
                  escapeHtml(page.title || page.url) + '</a>' +
                  ICONS.rightUp + '</li>'
                )
              })
              .join('') +
            '</ul>'
        }
        return (
          '<div class="' + cls + ' tl-line tl-open' + (wip ? ' wip' : '') + '">' +
          '<span class="tl-ico">' + (allFailed ? ICONS.browseWarn : ICONS.browse) + '</span>' +
          '<div class="tl-open-body">' +
          '<div class="tl-text">' + escapeHtml(openLabel) + '</div>' +
          pages +
          '</div></div>'
        )
      })
      .join('')
    return items ? '<div class="tl">' + items + '</div>' : ''
  }

  function reasoningHtml(m) {
    var hasSteps = !!(m.steps && m.steps.length)
    if (!m.reasoning && !hasSteps && m.status !== 'reasoning' && !m.reasoningLabel) return ''
    // 通话模式强制关闭深度思考：不出现「已思考」标题，联网时只把搜索步骤直接展示出来。
    if (m.callMode) {
      if (!hasSteps) return ''
      return (
        '<div class="reasoning steps-only">' +
        '<div class="reasoning-body show">' +
        stepsHtml(m) +
        '</div></div>'
      )
    }
    // 没开深度思考但用了搜索时，也直接展示搜索步骤，避免出现「已思考（用时 1 秒）」。
    if (!m.reasoning && hasSteps && m.status !== 'reasoning' && !m.reasoningLabel) {
      return (
        '<div class="reasoning steps-only">' +
        '<div class="reasoning-body show">' +
        stepsHtml(m) +
        '</div></div>'
      )
    }
    var head =
      m.reasoningLabel
        ? m.reasoningLabel
        : m.status === 'reasoning'
        ? L.thinking
        : m.status === 'aborted'
          ? L.stopped
          : m.dshActions && m.reasoning
            ? '思考 · ' + String(m.reasoning).replace(/[*#>]/g, '').trim().split('\n')[0].slice(0, 24)
            : L.thoughtSeconds.replace('%d', String(m.reasoningSeconds || 1))
    return (
      '<div class="reasoning">' +
      '<div class="reasoning-head ' + (m.reasoningExpanded ? 'open' : '') + '">' +
      '<span class="think">' + ICONS.think + '</span>' +
      '<span class="label">' + escapeHtml(head) + '</span>' +
      '<span class="chev">' + ICONS.chev14 + '</span>' +
      '</div>' +
      '<div class="reasoning-body ' + (m.reasoningExpanded ? 'show' : '') + '">' +
      (hasSteps
        ? stepsHtml(m)
        : '<div class="content"><span class="dot"></span>' +
          (window.DP ? DP.renderMarkdown(m.reasoning || '') : '') +
          '</div>') +
      '</div>' +
      '</div>'
    )
  }

  function formatTokens(v) {
    v = Number(v) || 0
    if (v >= 1000000) return (v / 1000000).toFixed(1) + 'M'
    if (v >= 1000) return Math.round(v / 1000) + 'K'
    return String(v)
  }

  function dshRunningHtml(m) {
    var step = m.dshStep
      ? '<div class="dsh-step">' + escapeHtml(m.dshStep) + '</div>'
      : ''
    return (
      '<div class="dsh-run">' + step +
      '<div class="dsh-running">' +
      '<span class="dsh-whale" role="img" aria-hidden="true"></span>' +
      '<span class="dsh-run-label">' + escapeHtml(m.reasoningLabel || '深度求索中') + '</span>' +
      '</div></div>'
    )
  }

  function actionsHtml(m, sessionTokens) {
    var parts = []
    if (m.dshActions) {
      parts.push('<span class="icon" data-action="copy">' + ICONS.copy + '</span>')
      var tok = formatTokens(m.usageTokens || 0)
      parts.push('<span class="usage" data-action="usage">' + ICONS.usage + '<span class="usage-text">用量 ' + tok + ' tok</span></span>')
      if (m.timeLabel) parts.push('<span class="_1KfHza_timeEnd" style="margin-left:auto;font-size:12px;opacity:.6">' + escapeHtml(m.timeLabel) + '</span>')
      return '<div class="actions dsh">' + parts.join('') + '</div>'
    }
    if (m.branchCount > 1) {
      parts.push(
        '<span class="branch">' +
          '<span class="chev' + (m.branchIndex <= 1 ? ' disabled' : '') + '" data-action="branch-prev">' + ICONS.left + '</span>' +
          '<span>' + m.branchIndex + '/' + m.branchCount + '</span>' +
          '<span class="chev' + (m.branchIndex >= m.branchCount ? ' disabled' : '') + '" data-action="branch-next">' + ICONS.right + '</span>' +
        '</span>'
      )
    }
    parts.push('<span class="icon" data-action="copy">' + ICONS.copy + '</span>')
    parts.push('<span class="icon" data-action="speak">' + ICONS.speaker + '</span>')
    parts.push('<span class="icon" data-action="share">' + ICONS.share + '</span>')
    if (m.usage) {
      parts.push('<span class="icon usage" data-action="usage">' + ICONS.usage + '</span>')
    }
    parts.push('<span class="spacer"></span>')
    parts.push('<span class="icon retry" data-action="regenerate">' + ICONS.refresh + '</span>')
    return '<div class="actions">' + parts.join('') + '</div>'
  }


  function moveTabInd(tabs) {
    if (!tabs) return
    var active = tabs.querySelector('.md-tab.active')
    var ind = tabs.querySelector('.md-tab-ind')
    if (!active || !ind) return
    var tr = tabs.getBoundingClientRect()
    var ar = active.getBoundingClientRect()
    ind.style.width = ar.width + 'px'
    ind.style.transform = 'translateX(' + (ar.left - tr.left) + 'px)'
  }

  function setCodeTab(pre, mode) {
    var bar = pre.previousElementSibling
    var wrap = pre.nextElementSibling
    if (!bar || !wrap || !wrap.classList.contains('md-code-preview')) return
    var preview = mode === 'preview'
    pre.classList.toggle('previewing', preview)
    wrap.classList.toggle('show', preview)
    bar.querySelectorAll('.md-tab').forEach(function (b) {
      b.classList.toggle('active', b.getAttribute('data-mode') === mode)
    })
    var copyBtn = bar.querySelector('.md-code-copy')
    if (copyBtn) copyBtn.style.display = preview ? 'none' : ''
    if (preview && !wrap.dataset.ready) {
      wrap.dataset.ready = '1'
      var code = pre.querySelector('code')
      var frame = document.createElement('iframe')
      frame.className = 'md-code-preview-frame'
      frame.setAttribute('sandbox', 'allow-scripts allow-forms allow-modals')
      frame.addEventListener('load', function () { frame.classList.add('loaded') })
      frame.srcdoc = code ? code.textContent : pre.textContent
      wrap.appendChild(frame)
    }
    moveTabInd(bar.querySelector('.md-code-tabs'))
  }

  function copyCode(pre, button) {
    var code = pre.querySelector('code')
    var text = (code ? code.textContent : pre.textContent).replace(/\n$/, '')
    if (window.AndroidHost && window.AndroidHost.copy) window.AndroidHost.copy(text)
    if (button) {
      button.innerHTML = ICONS.check16
      setTimeout(function () { button.innerHTML = ICONS.copy16 }, 1200)
    }
  }

  function decorateCodeBlocks() {
    var blocks = document.querySelectorAll('#list pre.md-code-block')
    for (var i = 0; i < blocks.length; i++) {
      var pre = blocks[i]
      var prev = pre.previousElementSibling
      if (prev && prev.classList && prev.classList.contains('md-code-bar')) continue
      var code = pre.querySelector('code')
      var lang = ''
      if (code && code.className) {
        var m = code.className.match(/language-([\w+#.-]+)/)
        if (m) lang = m[1]
      }
      var isHtml = lang === 'html' || lang === 'htm'
      var bar = document.createElement('div')
      bar.className = 'md-code-bar'

      if (isHtml) {
        var tabs = document.createElement('div')
        tabs.className = 'md-code-tabs'
        tabs.innerHTML = '<span class="md-tab-ind"></span>' +
          '<button type="button" class="md-tab active" data-mode="code">代码</button>' +
          '<button type="button" class="md-tab" data-mode="preview">预览</button>'
        ;(function (preEl, tabsEl) {
          tabsEl.addEventListener('click', function (e) {
            var b = e.target.closest && e.target.closest('.md-tab')
            if (!b) return
            e.preventDefault()
            e.stopPropagation()
            setCodeTab(preEl, b.getAttribute('data-mode'))
          })
        })(pre, tabs)
        bar.appendChild(tabs)
      } else {
        var label = document.createElement('span')
        label.className = 'md-code-lang'
        label.textContent = lang || 'text'
        bar.appendChild(label)
      }

      var spacer = document.createElement('span')
      spacer.className = 'md-code-spacer'
      bar.appendChild(spacer)

      var copyBtn = document.createElement('button')
      copyBtn.type = 'button'
      copyBtn.className = 'md-code-btn md-code-copy'
      copyBtn.setAttribute('aria-label', '复制代码')
      copyBtn.innerHTML = ICONS.copy16
      ;(function (preEl, btn) {
        btn.addEventListener('click', function (e) {
          e.preventDefault()
          e.stopPropagation()
          copyCode(preEl, btn)
        })
      })(pre, copyBtn)
      bar.appendChild(copyBtn)

      var expandBtn = document.createElement('button')
      expandBtn.type = 'button'
      expandBtn.className = 'md-code-btn md-code-expand'
      expandBtn.setAttribute('aria-label', '放大查看')
      expandBtn.innerHTML = ICONS.expand16
      ;(function (preEl) {
        expandBtn.addEventListener('click', function (e) {
          e.preventDefault()
          e.stopPropagation()
          openCodeViewer(preEl)
        })
      })(pre)
      bar.appendChild(expandBtn)

      pre.parentNode.insertBefore(bar, pre)

      var wrap = document.createElement('div')
      wrap.className = 'md-code-preview'
      pre.parentNode.insertBefore(wrap, pre.nextSibling)
    }
    requestAnimationFrame(function () {
      document.querySelectorAll('.md-code-tabs').forEach(moveTabInd)
    })
  }

  // ---------- 放大：交给原生新页面 ----------
  function openCodeViewer(pre) {
    var code = pre.querySelector('code')
    var lang = ''
    if (code && code.className) {
      var m = code.className.match(/language-([\w+#.-]+)/)
      if (m) lang = m[1]
    }
    var text = (code ? code.textContent : pre.textContent).replace(/\n$/, '')
    var html = code ? code.innerHTML : pre.innerHTML
    if (window.AndroidHost && window.AndroidHost.openCodeViewer) {
      window.AndroidHost.openCodeViewer(lang, text, html)
    }
  }

  /**
   * 回答末尾的「N 个网页」：官方 .summary 胶囊 —— 左侧最多 4 个站点图标（重叠 -4px），
   * 右侧文案，点击打开来源列表。数据来自原生下发的 m.sources。
   */
  function sourcesHtml(m) {
    if (!(m.sourcesCount > 0)) return ''
    var list = m.sources && m.sources.length ? m.sources : []
    var thumbs = ''
    var n = Math.min(4, list.length)
    for (var i = 0; i < n; i++) {
      var icon = list[i] && list[i].siteIcon ? list[i].siteIcon : ''
      // 兜底图标垫在底层：图标加载失败时 img 被移除，露出链接图形
      thumbs +=
        '<span class="src-logo">' + ICONS.link14 +
        (icon ? '<img src="' + escapeHtml(icon) + '" alt="" onerror="this.remove()">' : '') +
        '</span>'
    }
    if (!thumbs) thumbs = '<span class="src-logo">' + ICONS.link14 + '</span>'
    return (
      '<div class="sources" data-action="sources" role="button">' +
      '<span class="src-group">' + thumbs + '</span>' +
      '<span class="src-label">' +
        escapeHtml(L.sourceCount.replace('%d', String(m.sourcesCount))) + '</span>' +
      '</div>'
    )
  }

  function attachmentExtension(name) {
    var value = String(name || '')
    var dot = value.lastIndexOf('.')
    return dot >= 0 ? value.slice(dot + 1).toUpperCase().slice(0, 4) : 'FILE'
  }

  /** 用户消息里的图片和文件，位于文字气泡上方；纯附件消息不生成空气泡。 */
  var FILE_GRADIENTS = {
    PDF: ['#EE5872', '#FF7033'],
    DOC: ['#2B579A', '#3C7DD9'],
    DOCX: ['#2B579A', '#3C7DD9'],
    XLS: ['#7FB960', '#4FC486'],
    XLSX: ['#7FB960', '#4FC486'],
    CSV: ['#7FB960', '#4FC486'],
    PPT: ['#D24726', '#F08C2E'],
    PPTX: ['#D24726', '#F08C2E'],
    TXT: ['#5A86FF', '#5871FF'],
    MD: ['#5A86FF', '#5871FF'],
    ZIP: ['#8E8E93', '#636366']
  }

  function userAttachmentsHtml(m) {
    var items = m.attachments || []
    if (!items.length) return ''
    var hasDocument = false
    for (var d = 0; d < items.length; d++) {
      if (!items[d].isImage) {
        hasDocument = true
        break
      }
    }
    var parts = []
    for (var i = 0; i < items.length; i++) {
      var item = items[i] || {}
      var name = escapeHtml(item.name || L.attachment)
      var ext = attachmentExtension(item.name)
      if (item.isImage) {
        var img = item.imageUrl
          ? '<img src="' + escapeHtml(item.imageUrl) + '" alt="' + name +
            '" loading="lazy" onerror="this.style.display=\'none\'">'
          : ''
        parts.push(
          '<div class="user-file-image" title="' + name + '">' +
            '<span class="user-file-fallback">' + escapeHtml(ext) + '</span>' +
            img +
          '</div>'
        )
      } else {
        var size = item.sizeLabel
          ? '<span class="user-file-size">' + escapeHtml(item.sizeLabel) + '</span>'
          : ''
        var grad = FILE_GRADIENTS[ext] || ['#8E8E93', '#636366']
        parts.push(
          '<div class="user-file-card" title="' + name + '">' +
            '<span class="user-file-badge" style="background:linear-gradient(135deg,' +
              grad[0] + ',' + grad[1] + ')">' + escapeHtml(ext || 'FILE') + '</span>' +
            '<span class="user-file-meta"><span class="user-file-name">' + name + '</span>' + size + '</span>' +
          '</div>'
        )
      }
    }
    return (
      '<div class="user-files' + (hasDocument ? ' has-doc' : '') + '">' +
      parts.join('') +
      '</div>'
    )
  }

  function selCheck(id) {
    var on = !!selectedIds[id]
    var style =
      'position:absolute;left:0;top:0;width:26px;height:26px;border-radius:50%;' +
      'box-sizing:border-box;border:1.5px solid ' + (on ? 'var(--link)' : 'var(--fg3,#6b6b6d)') + ';' +
      'background:' + (on ? 'var(--link)' : 'transparent') + ';'
    var tick = on
      ? '<i style="position:absolute;left:9px;top:5px;width:5px;height:10px;border:solid #fff;border-width:0 2px 2px 0;transform:rotate(45deg);"></i>'
      : ''
    return (
      '<span class="sel-check" style="' + style + '" data-action="toggle-select" ' +
      'role="checkbox" aria-checked="' + (on ? 'true' : 'false') + '">' + tick + '</span>'
    )
  }

  /**
   * 正文 Markdown + 网页引用角标。
   * API 的 citations_delta 在文本块末尾到达，原生只记录 offset（块尾空白之前）。
   * 这里先把私有区占位符插进 Markdown，渲染成 HTML 后再换成可点击角标；
   * text 本身保持干净，复制、朗读和后续上下文不使用角标。
   */
  function renderMarkdownWithCitations(m) {
    var text = m.text || ''
    if (!window.DP) return escapeHtml(text)
    var citations = m.citations || []
    if (!citations.length) return DP.renderMarkdown(text)

    var marks = []
    var seen = {}
    for (var i = 0; i < citations.length; i++) {
      var c = citations[i]
      if (!c || !c.url) continue
      if (!/^https?:\/\//i.test(c.url)) continue
      var num = parseInt(c.index, 10)
      if (!(num > 0) || isNaN(num)) continue
      var offset = parseInt(c.offset, 10)
      if (isNaN(offset)) continue
      if (offset < 0) continue
      if (offset > text.length) offset = text.length
      var key = offset + '|' + c.url
      if (seen[key]) continue
      seen[key] = true
      marks.push({
        offset: offset,
        seq: i,
        num: num,
        url: c.url,
        title: c.title || '',
      })
    }
    if (!marks.length) return DP.renderMarkdown(text)
    marks.sort(function (a, b) {
      return (a.offset - b.offset) || (a.seq - b.seq)
    })

    // 相邻引用分组：插入点相同或中间只隔空格/制表符的角标算同一组。
    // 例如正文里连着的 [1][10][12]，点任意一个都弹出 1/10/12 三张来源卡片。
    var group = []
    function flushGroup() {
      if (!group.length) return
      var nums = []
      for (var gi = 0; gi < group.length; gi++) {
        if (nums.indexOf(group[gi].num) < 0) nums.push(group[gi].num)
      }
      var csv = nums.join(',')
      for (var gj = 0; gj < group.length; gj++) group[gj].groupCsv = csv
      group = []
    }
    for (var g = 0; g < marks.length; g++) {
      var curMark = marks[g]
      if (group.length) {
        var prevMark = group[group.length - 1]
        var from = Math.min(prevMark.offset, text.length)
        var to = Math.min(curMark.offset, text.length)
        var gap = to > from ? text.slice(from, to) : ''
        // 换行表示跨段/跨块，不并入同一组
        if (
          curMark.offset !== prevMark.offset &&
          (gap.indexOf('\n') >= 0 || !/^[ \t]*$/.test(gap))
        ) {
          flushGroup()
        }
      }
      group.push(curMark)
    }
    flushGroup()

    var source = ''
    var pos = 0
    for (var j = 0; j < marks.length; j++) {
      var at = marks[j].offset
      if (at < pos) at = pos
      source += text.slice(pos, at)
      source += '\uE000' + j + '\uE001'
      pos = at
    }
    source += text.slice(pos)

    var html = DP.renderMarkdown(source)
    return html.replace(/\uE000(\d+)\uE001/g, function (_, raw) {
      var mark = marks[Number(raw)]
      if (!mark) return ''
      var label = mark.title
        ? ('来源 ' + mark.num + '：' + mark.title)
        : ('来源 ' + mark.num)
      return (
        '<a class="ds-markdown-cite" href="' + escapeHtml(mark.url) +
        '" data-action="citation" data-cite-group="' +
        escapeHtml(mark.groupCsv || String(mark.num)) +
        '" aria-label="' + escapeHtml(label) + '">' + escapeHtml(String(mark.num)) +
        '</a>'
      )
    })
  }

  function renderMessage(m, sessionTokens, isLast) {
    var id = escapeHtml(m.id)
    if (m.role === 'user') {
      var userBranch = ''
      if (m.branchCount > 1) {
        userBranch =
          '<div class="user-branch">' +
          '<span class="chev' + (m.branchIndex <= 1 ? ' disabled' : '') + '" data-action="branch-prev">' + ICONS.left + '</span>' +
          '<span>' + m.branchIndex + '/' + m.branchCount + '</span>' +
          '<span class="chev' + (m.branchIndex >= m.branchCount ? ' disabled' : '') + '" data-action="branch-next">' + ICONS.right + '</span>' +
          '</div>'
      }
      var bubble = m.text
        ? '<div class="bubble-shell" data-prompt-id="' + id + '">' +
            '<div class="bubble">' + escapeHtml(m.text) + '</div>' +
            '<button type="button" class="bubble-toggle" data-action="toggle-prompt" ' +
              'aria-label="' + escapeHtml(L.expandPrompt) + '" aria-expanded="false">' +
              ICONS.down + '</button>' +
          '</div>'
        : ''
      return (
        '<div class="msg user' + (selecting ? ' selectable' : '') + '" data-id="' + id + '"' +
        (selecting ? ' style="position:relative;padding-left:62px;"' : '') + '>' +
        (selecting ? selCheck(id) : '') +
        userAttachmentsHtml(m) +
        bubble +
        userBranch + '</div>'
      )
    }
    var streaming = m.status === 'streaming' || m.status === 'reasoning'
    var body = ''
    if (m.status === 'failed') {
      body = '<div class="hint">' + escapeHtml(m.errorHint || L.networkRetry) +
        (m.needsConfig
          ? '<br><button type="button" class="hint-action" data-action="settings" style="margin-top:8px;padding:6px 14px;border-radius:999px;border:1px solid rgba(140,140,140,.55);background:transparent;color:inherit;font-size:13px;">去设置</button>'
          : '') +
        '</div>'
    } else if (m.text) {
      body = renderMarkdownWithCitations(m)
    }
    // 未开深度思考时，「正在阅读」占正文第一行（左对齐），读完后被正式内容替换
    if (m.pendingLine) {
      body = '<div class="pending-line">' + escapeHtml(m.pendingLine) + '</div>' + body
    }
    var sources = sourcesHtml(m)
    var hint = ''
    if (m.status === 'completed' && m.finishReason === 'length') {
      hint = '<div class="hint">' + escapeHtml(L.truncated) + '</div>'
    }
    // 只有最后一条 assistant、内容可续写、且没有联网工具块时才显示「继续生成」。
    // 官方 API：使用过 deepseek_web_search / deepseek_read_url 的回复不能续写（会返回 400）。
    var continueRow = ''
    var hasContinueContent = !!(m.text && m.text.trim())
    var hasToolSteps = (m.steps || []).some(function (s) { return s && s.type && s.type !== 'thinking' })
    var stopReason = m.finishReason || ''
    var continueAllowed = !!isLast && hasContinueContent &&
      (m.status === 'aborted' || (m.status === 'completed' && stopReason === 'length')) &&
      !hasToolSteps && !(m.sourcesCount > 0) &&
      stopReason !== 'refusal' && stopReason !== 'tool_use'
    if (continueAllowed) {
      continueRow =
        '<div class="continue-row"><button type="button" class="continue-btn" data-action="continue">' +
          escapeHtml(L.continue) + '</button></div>'
    }
    return (
      '<div class="msg assistant' + (streaming ? ' streaming' : '') + (selecting ? ' selectable' : '') + '" data-id="' + id + '"' +
      (selecting ? ' style="position:relative;padding-left:62px;"' : '') + '>' +
      (selecting ? selCheck(id) : '') +
      (m.dshRunning ? dshRunningHtml(m) : reasoningHtml(m)) +
      '<div class="body">' + body + '</div>' +
      sources +
      hint +
      continueRow +
      (!m.callMode && (m.status === 'completed' || m.status === 'aborted') ? actionsHtml(m, sessionTokens) : '') +
      '</div>'
    )
  }

  // 每条的 HTML 缓存：流式回答只重画变化的那一条，不整页重刷
  // 多选分享：进入后每条消息左侧出现勾选圈，底部由原生浮层操作
  var selecting = false
  var selectedIds = {}

  function selectionIds() {
    return Object.keys(selectedIds).filter(function (k) { return selectedIds[k] })
  }

  function notifySelection() {
    var ids = selectionIds()
    var total = document.querySelectorAll('#list .msg').length
    if (window.AndroidHost && window.AndroidHost.onShareSelection) {
      window.AndroidHost.onShareSelection(ids.length, total)
    }
    if (window.AndroidHost && window.AndroidHost.selectionChanged) {
      window.AndroidHost.selectionChanged(ids.length, JSON.stringify(ids))
    }
  }

  function enterSelection(id) {
    selecting = true
    selectedIds = {}
    if (id) selectedIds[id] = true
    render(true)
    notifySelection()
  }

  function exitSelection() {
    selecting = false
    selectedIds = {}
    render(true)
    notifySelection()
  }

  function toggleSelect(id) {
    if (!selecting || !id) return
    selectedIds[id] = !selectedIds[id]
    render(true)
    notifySelection()
  }

  function toggleSelectAll() {
    var all = document.querySelectorAll('#list .msg')
    var ids = []
    for (var i = 0; i < all.length; i++) ids.push(all[i].getAttribute('data-id'))
    var every = ids.length > 0 && ids.every(function (id) { return selectedIds[id] })
    selectedIds = {}
    if (!every) ids.forEach(function (id) { selectedIds[id] = true })
    render(true)
    notifySelection()
  }

  // 原生「全选」按钮切换时调用
  window.setShareAll = function (on) { window.applyShareSelectAll(on) }
  window.applyShareSelectAll = function (on) {
    if (!selecting) return
    var all = document.querySelectorAll('#list .msg')
    selectedIds = {}
    if (on) {
      for (var i = 0; i < all.length; i++) selectedIds[all[i].getAttribute('data-id')] = true
    }
    render(true)
    notifySelection()
  }

  var lastHtml = []
  // 刚在本地点开/收起的消息：原生把同样的状态回显回来时不要再重画一次（重画会让整条闪一下）
  var pendingToggleId = ''
  // 展开/收起引起的高度变化不该把列表拽到底部（表现就是一跳 + 底部闪一下）
  var suppressStickOnce = false

  /** 去掉展开态 class，用来判断"这次变化是不是只有展开/收起" */
  function stripToggleClasses(html) {
    return html
      .replace(/class="reasoning-head open"/g, 'class="reasoning-head"')
      .replace(/class="reasoning-body show"/g, 'class="reasoning-body"')
  }

  // 长提示词的展开状态只保存在网页侧；增量重绘后按消息 id 恢复。
  var expandedPrompts = Object.create(null)

  /** 用实际布局高度判断是否超长，避免中英文、换行和字体档位造成固定字数误判。 */
  function preparePromptCards() {
    var rootPx = parseFloat(getComputedStyle(document.documentElement).fontSize) || 16
    var collapsedPx = rootPx * 11
    var shells = document.querySelectorAll('.msg.user .bubble-shell')
    for (var i = 0; i < shells.length; i++) {
      var shell = shells[i]
      var bubble = shell.querySelector('.bubble')
      var toggle = shell.querySelector('.bubble-toggle')
      if (!bubble || !toggle) continue
      var id = shell.getAttribute('data-prompt-id') || ''
      shell.classList.remove('is-long')
      var isLong = bubble.scrollHeight > collapsedPx + 1
      shell.classList.toggle('is-long', isLong)
      var expanded = !!(isLong && expandedPrompts[id])
      shell.classList.toggle('expanded', expanded)
      toggle.setAttribute('aria-expanded', expanded ? 'true' : 'false')
      toggle.setAttribute('aria-label', expanded ? L.collapsePrompt : L.expandPrompt)
    }
  }

  function buildHtml() {
    var list = document.getElementById('list')
    var sessionTokens = Number(list.dataset.sessionTokens || 0)
    var out = []
    for (var i = 0; i < messages.length; i++) {
      out.push(renderMessage(messages[i], sessionTokens, i === messages.length - 1))
    }
    return out
  }

  function renderFull(list, html) {
    list.innerHTML = html.join('')
    lastHtml = html
    decorateCodeBlocks()
    preparePromptCards()
  }

  function render() {
    var list = document.getElementById('list')
    if (!list) return
    var next = buildHtml()
    // 条数变少、或对应位置的消息 id 变了（切换会话）→ 整页重建；否则逐条比对
    var rebuild = pendingFullRender || next.length < lastHtml.length
    if (!rebuild) {
      for (var i = 0; i < lastHtml.length; i++) {
        var el = list.children[i]
        if (!el || el.getAttribute('data-id') !== messages[i].id) {
          rebuild = true
          break
        }
      }
    }
    if (rebuild) {
      renderFull(list, next)
    } else {
      for (var j = 0; j < next.length; j++) {
        if (next[j] === lastHtml[j]) continue
        // 本地刚切换过展开态、且这一条的其余内容完全一致 → 保持现有 DOM，不重画
        if (
          pendingToggleId &&
          messages[j] &&
          messages[j].id === pendingToggleId &&
          stripToggleClasses(next[j]) === stripToggleClasses(lastHtml[j] || '')
        ) {
          continue
        }
        if (j < lastHtml.length && list.children[j]) {
          list.children[j].outerHTML = next[j]
        } else {
          list.insertAdjacentHTML('beforeend', next[j])
        }
      }
      lastHtml = next
      decorateCodeBlocks()
      preparePromptCards()
    }
    pendingToggleId = ''
    if (rebuild) pendingFullRender = false
    if (stickToBottom && !suppressStickOnce) list.scrollTop = list.scrollHeight
    suppressStickOnce = false
    updateOverlays()
    // 增量替换会丢 class，重渲染后把朗读态补回去
    if (window.__readingId) window.setReadingMessage(window.__readingId)
    if (stickToBottom) {
      requestAnimationFrame(function () {
        if (stickToBottom) list.scrollTop = list.scrollHeight
      })
    }
    if (shareMode) shareDecorate()
    if (window.AndroidHost && window.AndroidHost.onContentChanged) window.AndroidHost.onContentChanged()
  }

  /** 「设置 → 字体大小」：整页字号都是 rem，改根字号即可让正文/思考/代码一起缩放 */
  function applyFontScale(fs) {
    if (!fs) return
    document.documentElement.style.fontSize = (16 * fs).toFixed(2) + 'px'
  }

  window.setTheme = function (theme) {
    if (!theme) return
    var s = document.documentElement.style
    applyFontScale(theme.fs)
    if (theme.bg) s.setProperty('--bg', theme.bg)
    s.setProperty('--fg', theme.fg)
    s.setProperty('--fg2', theme.fg2)
    s.setProperty('--outline', theme.outline)
    s.setProperty('--link', theme.link)
    s.setProperty('--codeBg', theme.codeBg)
    s.setProperty('--bubble', theme.bubble)
    s.setProperty('--surface2', theme.surface2)
    if (theme.codeBlock) s.setProperty('--codeBlock', theme.codeBlock)
    if (theme.codeBanner) s.setProperty('--codeBanner', theme.codeBanner)
    if (theme.inlineCode) s.setProperty('--inlineCode', theme.inlineCode)
    s.setProperty('--thinkLine', theme.dark ? 'rgba(255,255,255,.14)' : '#e5e5e5')
    s.setProperty('--thinkDot', theme.dark ? '#adb2b8' : '#a2a4a6')
    document.body.classList.toggle('dark', !!theme.dark)
    document.body.classList.toggle('light', !theme.dark)
  }

  /**
   * 自定义字体：url 为空则恢复系统字体。
   * 只换正文/标题/界面文字，代码块保持等宽（pre/code 里的 font-family 优先级更高）。
   */
  var customFontEl = null
  window.setFont = function (url) {
    if (!customFontEl) {
      customFontEl = document.createElement('style')
      customFontEl.id = 'ds-custom-font'
      document.head.appendChild(customFontEl)
    }
    if (!url) {
      customFontEl.textContent = ''
      document.body.style.removeProperty('font-family')
      return
    }
    customFontEl.textContent =
      "@font-face{font-family:'DsCustom';src:url('" + url + "');font-display:swap}" +
      // 用 !important 压过 style.css 里 body 的字体声明；代码块与公式单独保留等宽/数学字体
      "html body,html body .ds-markdown,html body .ds-markdown *{font-family:'DsCustom',-apple-system,'Noto Sans CJK SC',sans-serif!important}" +
      "html body code,html body pre,html body pre *,html body kbd{font-family:'Roboto Mono','SFMono-Regular',Consolas,monospace!important}" +
      "html body .katex,html body .katex *{font-family:KaTeX_Main,'Times New Roman',serif!important}"
    // 兜底：直接写行内样式，避免样式表被更高优先级规则盖住
    document.body.style.fontFamily = "'DsCustom', -apple-system, 'Noto Sans CJK SC', sans-serif"
  }

  // 原生调用：进入/退出多选（原生分享面板用的是 enterShareMode / exitShareMode）
  window.enterShareMode = function () { enterSelection('') }
  window.exitShareMode = function () { exitSelection() }
  window.enterSelection = function (id) { enterSelection(id) }
  window.exitSelection = function () { exitSelection() }
  window.toggleSelectAll = function () { toggleSelectAll() }

  window.setSessionTokens = function (n) {
    document.getElementById('list').dataset.sessionTokens = String(n || 0)
  }

  window.setMessages = function (json) {
    try {
      var payload = typeof json === 'string' ? JSON.parse(json) : json
      // 首帧就按当前档位排：否则会先按 16px 画一遍再跳大，能看见一次抖动
      applyFontScale(payload.fs)
      window.setLocale(payload.locale)
      messages = payload.messages || []
      generating = !!payload.generating
      document.body.classList.toggle('call-mode', !!payload.callMode)
      document.getElementById('list').dataset.sessionTokens = String(payload.sessionTokens || 0)
    } catch (e) {
      console.error('setMessages parse failed: ' + e)
      messages = []
    }
    render()
  }

  window.scrollToTop = function () {
    var list = document.getElementById('list')
    list.scrollTop = 0
    stickToBottom = false
  }

  window.scrollToBottom = function () {
    var list = document.getElementById('list')
    list.scrollTop = list.scrollHeight
    stickToBottom = true
  }

  // ---------- 分享选择模式 ----------
  var shareMode = false
  var shareSelected = {}

  function shareNodes() {
    return Array.prototype.slice.call(document.querySelectorAll('#list .msg'))
  }

  function shareCount() {
    var n = 0
    shareNodes().forEach(function (el) {
      if (shareSelected[el.getAttribute('data-id')]) n++
    })
    return n
  }

  function shareUpdate() {
    if (window.AndroidHost && window.AndroidHost.onShareSelection) {
      window.AndroidHost.onShareSelection(shareCount(), shareNodes().length)
    }
  }

  function shareDecorate() {
    shareNodes().forEach(function (el) {
      var id = el.getAttribute('data-id')
      var box = el.querySelector(':scope > .share-check')
      if (!box) {
        box = document.createElement('div')
        box.className = 'share-check'
        el.insertBefore(box, el.firstChild)
      }
      box.classList.toggle('checked', !!shareSelected[id])
      el.classList.toggle('share-selected', !!shareSelected[id])
    })
  }

  window.enterShareMode = function () {
    shareMode = true
    document.body.classList.add('share-mode')
    shareSelected = {}
    shareDecorate()
    shareUpdate()
    var first = document.querySelector('.share-check')
    var rect = first ? first.getBoundingClientRect() : null
    return 'nodes=' + shareNodes().length + ' checks=' + document.querySelectorAll('.share-check').length +
      ' rect=' + (rect ? [rect.x, rect.y, rect.width, rect.height].join(',') : 'null') +
      ' display=' + (first ? getComputedStyle(first).display : 'none')
  }

  window.exitShareMode = function () {
    shareMode = false
    document.body.classList.remove('share-mode')
    shareNodes().forEach(function (el) {
      el.classList.remove('share-selected')
      var box = el.querySelector(':scope > .share-check')
      if (box) box.remove()
    })
  }

  window.setShareAll = function (on) {
    shareNodes().forEach(function (el) {
      shareSelected[el.getAttribute('data-id')] = !!on
    })
    shareDecorate()
    shareUpdate()
  }

  // 长截图开头的品牌标：直接内联官方鲸鱼轮廓，避免离屏 WebView 依赖 file:// 资源
  var SHARE_WHALE_PATH = 'M16.45 3.35 L16.56 3.35 L16.66 3.41 L16.75 3.54 L16.83 3.73 L16.9 3.98 L16.99 4.2 L17.1 4.4 L17.22 4.57 L17.37 4.71 L17.53 4.83 L17.71 4.94 L17.9 5.03 L18.12 5.1 L18.32 5.19 L18.49 5.3 L18.66 5.42 L18.8 5.57 L18.91 5.72 L19.0 5.88 L19.07 6.05 L19.1 6.23 L19.15 6.36 L19.2 6.45 L19.26 6.5 L19.34 6.5 L19.41 6.47 L19.48 6.42 L19.55 6.33 L19.62 6.23 L19.71 6.13 L19.82 6.04 L19.94 5.96 L20.09 5.89 L20.3 5.83 L20.59 5.77 L20.95 5.73 L21.37 5.69 L21.75 5.61 L22.07 5.49 L22.34 5.32 L22.56 5.1 L22.75 4.95 L22.93 4.86 L23.09 4.83 L23.24 4.87 L23.33 4.99 L23.39 5.21 L23.4 5.51 L23.36 5.91 L23.29 6.29 L23.18 6.67 L23.04 7.03 L22.86 7.39 L22.66 7.71 L22.45 8.0 L22.22 8.25 L21.97 8.46 L21.66 8.66 L21.3 8.84 L20.89 9.0 L20.43 9.14 L20.08 9.35 L19.85 9.61 L19.73 9.94 L19.73 10.34 L19.68 10.8 L19.59 11.34 L19.46 11.95 L19.28 12.63 L19.07 13.28 L18.82 13.9 L18.53 14.5 L18.21 15.07 L17.89 15.57 L17.59 16.0 L17.3 16.36 L17.01 16.65 L16.79 16.88 L16.65 17.06 L16.58 17.18 L16.58 17.25 L16.61 17.31 L16.66 17.34 L16.74 17.36 L16.85 17.36 L16.96 17.39 L17.09 17.44 L17.22 17.52 L17.37 17.63 L17.54 17.73 L17.73 17.82 L17.96 17.9 L18.21 17.97 L18.4 18.08 L18.52 18.22 L18.58 18.4 L18.58 18.61 L18.54 18.79 L18.45 18.93 L18.32 19.04 L18.14 19.11 L17.87 19.17 L17.51 19.2 L17.06 19.22 L16.53 19.22 L16.05 19.2 L15.64 19.17 L15.29 19.11 L15.01 19.04 L14.75 19.03 L14.51 19.09 L14.31 19.2 L14.13 19.38 L13.91 19.56 L13.64 19.74 L13.32 19.92 L12.97 20.1 L12.62 20.25 L12.28 20.37 L11.95 20.47 L11.62 20.54 L11.15 20.59 L10.52 20.61 L9.75 20.6 L8.82 20.56 L8.05 20.5 L7.44 20.41 L6.99 20.29 L6.7 20.15 L6.46 20.04 L6.27 19.97 L6.11 19.94 L6.01 19.94 L5.85 19.87 L5.63 19.75 L5.36 19.56 L5.04 19.31 L4.78 19.12 L4.58 19.0 L4.45 18.93 L4.38 18.93 L4.21 18.82 L3.94 18.59 L3.57 18.24 L3.11 17.77 L2.76 17.41 L2.53 17.14 L2.41 16.97 L2.41 16.9 L2.37 16.81 L2.3 16.7 L2.2 16.58 L2.05 16.43 L1.91 16.25 L1.77 16.04 L1.62 15.79 L1.48 15.5 L1.34 15.15 L1.19 14.74 L1.05 14.27 L0.91 13.73 L0.8 13.13 L0.73 12.47 L0.69 11.75 L0.69 10.96 L0.72 10.28 L0.77 9.71 L0.85 9.25 L0.96 8.89 L1.08 8.58 L1.2 8.31 L1.34 8.09 L1.48 7.91 L1.6 7.74 L1.69 7.58 L1.75 7.42 L1.78 7.28 L1.84 7.16 L1.91 7.05 L2.0 6.96 L2.11 6.89 L2.19 6.82 L2.24 6.75 L2.27 6.67 L2.27 6.6 L2.33 6.49 L2.46 6.33 L2.64 6.12 L2.89 5.87 L3.19 5.63 L3.53 5.4 L3.91 5.17 L4.34 4.96 L4.75 4.78 L5.15 4.64 L5.52 4.53 L5.88 4.46 L6.34 4.41 L6.89 4.4 L7.55 4.4 L8.3 4.44 L8.9 4.44 L9.34 4.4 L9.64 4.33 L9.78 4.23 L9.96 4.13 L10.18 4.04 L10.43 3.96 L10.71 3.89 L11.02 3.83 L11.36 3.8 L11.73 3.78 L12.13 3.78 L12.43 3.8 L12.64 3.83 L12.77 3.89 L12.81 3.96 L12.8 4.03 L12.74 4.1 L12.64 4.17 L12.5 4.24 L12.38 4.32 L12.27 4.41 L12.18 4.51 L12.11 4.62 L12.05 4.75 L12.02 4.91 L12.0 5.1 L12.0 5.32 L12.04 5.51 L12.11 5.69 L12.21 5.85 L12.36 6.0 L12.48 6.1 L12.59 6.17 L12.68 6.21 L12.75 6.21 L12.84 6.25 L12.95 6.34 L13.07 6.48 L13.22 6.66 L13.34 6.79 L13.45 6.88 L13.54 6.92 L13.61 6.92 L13.79 7.07 L14.08 7.35 L14.47 7.78 L14.97 8.35 L15.44 8.84 L15.89 9.23 L16.31 9.53 L16.71 9.75 L17.03 9.83 L17.28 9.77 L17.46 9.59 L17.56 9.27 L17.63 9.02 L17.64 8.86 L17.62 8.78 L17.55 8.78 L17.43 8.72 L17.27 8.6 L17.06 8.41 L16.81 8.16 L16.59 7.89 L16.39 7.6 L16.22 7.3 L16.08 6.98 L15.97 6.6 L15.9 6.17 L15.86 5.69 L15.86 5.16 L15.89 4.69 L15.94 4.3 L16.03 3.98 L16.13 3.73 L16.24 3.54 L16.35 3.41 Z M2.89 9.55 L2.64 9.59 L2.45 9.63 L2.3 9.69 L2.21 9.75 L2.18 9.82 L2.17 10.03 L2.19 10.36 L2.23 10.84 L2.3 11.45 L2.43 12.07 L2.61 12.71 L2.84 13.38 L3.13 14.06 L3.44 14.68 L3.78 15.25 L4.15 15.77 L4.54 16.24 L4.85 16.58 L5.09 16.82 L5.24 16.93 L5.31 16.93 L5.43 17.0 L5.61 17.12 L5.85 17.31 L6.13 17.56 L6.45 17.75 L6.81 17.9 L7.21 17.99 L7.63 18.02 L7.97 18.0 L8.2 17.93 L8.33 17.81 L8.37 17.63 L8.37 17.46 L8.33 17.3 L8.26 17.15 L8.15 17.0 L8.07 16.85 L8.02 16.69 L7.99 16.52 L7.99 16.34 L8.04 16.2 L8.13 16.09 L8.26 16.02 L8.44 15.99 L8.65 16.01 L8.88 16.1 L9.14 16.25 L9.42 16.47 L9.66 16.63 L9.84 16.74 L9.96 16.79 L10.03 16.79 L10.09 16.81 L10.15 16.84 L10.19 16.9 L10.23 16.97 L10.27 17.02 L10.33 17.06 L10.39 17.08 L10.46 17.08 L10.54 17.11 L10.63 17.18 L10.73 17.29 L10.84 17.43 L10.94 17.54 L11.02 17.61 L11.11 17.65 L11.18 17.65 L11.29 17.7 L11.45 17.81 L11.66 17.97 L11.91 18.18 L12.23 18.35 L12.63 18.48 L13.09 18.56 L13.63 18.59 L13.9 18.5 L13.9 18.26 L13.63 17.9 L13.09 17.4 L12.69 17.0 L12.42 16.72 L12.29 16.54 L12.29 16.47 L12.26 16.4 L12.21 16.33 L12.13 16.25 L12.02 16.18 L11.94 16.11 L11.88 16.04 L11.86 15.97 L11.86 15.9 L11.84 15.83 L11.8 15.78 L11.75 15.74 L11.68 15.7 L11.55 15.55 L11.37 15.28 L11.14 14.9 L10.86 14.39 L10.61 14.0 L10.42 13.72 L10.26 13.54 L10.16 13.47 L10.08 13.39 L10.02 13.32 L10.0 13.25 L10.0 13.18 L9.88 13.01 L9.65 12.74 L9.3 12.38 L8.83 11.91 L8.36 11.49 L7.88 11.12 L7.38 10.78 L6.88 10.5 L6.33 10.25 L5.72 10.03 L5.06 9.86 L4.34 9.71 L3.74 9.61 L3.26 9.56 Z M12.84 10.27 L12.73 10.3 L12.64 10.36 L12.57 10.43 L12.52 10.52 L12.48 10.62 L12.5 10.71 L12.57 10.78 L12.7 10.84 L12.88 10.87 L13.05 10.93 L13.21 11.0 L13.36 11.09 L13.5 11.2 L13.62 11.37 L13.71 11.62 L13.77 11.95 L13.81 12.34 L13.86 12.66 L13.93 12.91 L14.02 13.09 L14.13 13.2 L14.29 13.28 L14.5 13.33 L14.77 13.36 L15.1 13.36 L15.35 13.31 L15.52 13.22 L15.63 13.09 L15.67 12.91 L15.65 12.7 L15.58 12.45 L15.45 12.16 L15.27 11.84 L15.09 11.54 L14.89 11.28 L14.68 11.03 L14.47 10.82 L14.24 10.64 L13.99 10.5 L13.72 10.39 L13.43 10.32 L13.19 10.28 L12.99 10.26 Z M12.66 11.66 L12.63 11.77 L12.63 11.86 L12.66 11.93 L12.73 11.98 L12.84 12.02 L12.93 12.01 L13.0 11.96 L13.06 11.86 L13.09 11.71 L13.09 11.61 L13.06 11.54 L12.98 11.5 L12.88 11.5 L12.79 11.53 L12.72 11.58 Z'

  function shareHtmlStyle() {
    return 'html,body{height:auto!important;overflow:visible!important;background:#0F0F0F!important}' +
      'body.list-page{display:block!important;height:auto!important}' +
      // 左右内边距交给 .msg 自己的 24px，和正常消息区的间距完全一致
      '#list{position:static!important;inset:auto!important;height:auto!important;max-height:none!important;overflow:visible!important;padding:12px 0 40px!important}' +
      '#list .msg{margin:18px 0!important}' +
      '.share-check{display:none!important}' +
      '.msg .actions{display:none!important}' +
      '.msg.user{justify-content:flex-end!important}' +
      // 官方长图：蓝色鲸鱼标 + 蓝色小写 deepseek，左内边距就是消息区的 24px
      '.share-brand{display:flex;align-items:center;gap:8px;padding:56px 24px 24px;color:#5A7AE9;font-size:22px;font-weight:700;letter-spacing:.2px}' +
      '.share-brand svg{width:28px;height:28px;display:block;flex:none}' +
      // 底部只留免责声明，不做扫码继续聊 / 二维码
      '.share-footer{margin:0 24px;padding:26px 0 8px;border-top:1px solid #2A2A2A;color:#8C9094;font-size:13px;line-height:20px}'
  }

  window.__buildShareHtml = function () {
    var doc = document.documentElement.cloneNode(true)
    // 关键：克隆出来的是「多选态」DOM。若带着 share-mode，list.css 里
    // body.share-mode .msg{padding-left:56px!important} 会让长图左侧空出一大块，
    // 也会给列表本身加 34px 左缩进。去掉后长图就是正常消息区原样接下来的。
    var clonedBody = doc.querySelector('body')
    if (clonedBody) clonedBody.classList.remove('share-mode')
    doc.querySelectorAll('script').forEach(function (n) { n.remove() })
    doc.querySelectorAll('.share-check').forEach(function (n) { n.remove() })
    doc.querySelectorAll('.share-selected').forEach(function (n) { n.classList.remove('share-selected') })
    var list = doc.querySelector('#list')
    if (list) {
      Array.prototype.slice.call(list.children).forEach(function (el) {
        var id = el.getAttribute && el.getAttribute('data-id')
        if (!id || !shareSelected[id]) el.remove()
      })
      list.querySelectorAll('.actions').forEach(function (n) { n.remove() })
    }
    var body = doc.querySelector('body')
    if (body) {
      var brand = document.createElement('div')
      brand.className = 'share-brand'
      brand.innerHTML = '<svg viewBox="0 0 24 24" xmlns="http://www.w3.org/2000/svg">' +
        '<path fill="#5A7AE9" fill-rule="nonzero" d="' + SHARE_WHALE_PATH + '"/></svg><span>deepseek</span>'
      body.insertBefore(brand, body.firstChild)
      var footer = document.createElement('div')
      footer.className = 'share-footer'
      footer.textContent = '内容由 AI 生成，仅供参考'
      body.appendChild(footer)
    }
    var style = document.createElement('style')
    style.textContent = shareHtmlStyle()
    doc.querySelector('head').appendChild(style)
    return '<!doctype html>' + doc.outerHTML
  }


  // ---------- 长截屏：隐藏未选中内容，只保留选中段落 + 品牌头/免责声明 ----------
  var captureState = null

  window.capturePrepare = function () {
    var list = document.getElementById('list')
    if (!list) return ''
    var nodes = Array.prototype.slice.call(list.querySelectorAll('.msg'))
    captureState = {
      top: list.scrollTop,
      hidden: [],
      bodyHadShare: document.body.classList.contains('share-mode')
    }
    nodes.forEach(function (el) {
      var id = el.getAttribute('data-id')
      if (!shareSelected[id]) {
        captureState.hidden.push([el, el.style.display])
        el.style.display = 'none'
      }
    })
    list.querySelectorAll('.actions').forEach(function (n) {
      captureState.hidden.push([n, n.style.display])
      n.style.display = 'none'
    })
    document.querySelectorAll('.share-check').forEach(function (n) {
      captureState.hidden.push([n, n.style.display])
      n.style.display = 'none'
    })
    ;['#scrollbar', '.scrollbar', '.jump', '#jump', '#jumpBottom', '.jump-bottom', '#scrollThumb', '.scroll-thumb'].forEach(function (sel) {
      var el = document.querySelector(sel)
      if (el) {
        captureState.hidden.push([el, el.style.display])
        el.style.display = 'none'
      }
    })
    document.body.classList.remove('share-mode')

    // 固定定位的浮层（回到底部、滚动条）用 !important 隐藏，避免内联样式被别的逻辑覆盖
    var hideStyle = document.createElement('style')
    hideStyle.id = 'share-capture-hide'
    hideStyle.textContent =
      '#jumpBottom,.jump-bottom,#scrollbar,.scrollbar,#scrollThumb,.scroll-thumb,#thumb,.thumb{display:none!important;visibility:hidden!important}'
    document.head.appendChild(hideStyle)

    var brand = document.createElement('div')
    brand.id = 'share-brand-capture'
    brand.style.cssText = 'display:flex;align-items:center;padding:44px 24px 20px'
    brand.innerHTML =
      '<img src="deepseek-wordmark.svg" style="height:22px;width:auto;display:block;flex:none">'
    list.insertBefore(brand, list.firstChild)

    var footer = document.createElement('div')
    footer.id = 'share-footer-capture'
    footer.style.cssText = 'margin:12px 24px 44px;padding-top:18px;border-top:1px solid #2A2A2A;color:#8C9094;font-size:13px;line-height:20px'
    footer.textContent = '内容由 AI 生成，仅供参考'
    list.appendChild(footer)

    list.style.scrollBehavior = 'auto'
    list.scrollTop = 0
    return JSON.stringify({
      h: list.scrollHeight,
      vh: list.clientHeight,
      w: list.clientWidth,
      top: captureState.top
    })
  }

  window.captureMeasure = function () {
    var list = document.getElementById('list')
    return list ? list.scrollHeight : 0
  }

  window.captureScroll = function (y) {
    var list = document.getElementById('list')
    if (!list) return 0
    list.scrollTop = y
    return list.scrollTop
  }

  window.captureRestore = function () {
    var list = document.getElementById('list')
    var st = captureState
    if (!list || !st) return ''
    var hideStyle = document.getElementById('share-capture-hide')
    if (hideStyle) hideStyle.remove()
    var brand = document.getElementById('share-brand-capture')
    if (brand) brand.remove()
    var footer = document.getElementById('share-footer-capture')
    if (footer) footer.remove()
    st.hidden.forEach(function (pair) {
      if (pair[0]) pair[0].style.display = pair[1] || ''
    })
    if (st.bodyHadShare) document.body.classList.add('share-mode')
    list.style.scrollBehavior = ''
    list.scrollTop = st.top || 0
    captureState = null
    return 'ok'
  }

  // 切换会话（新对话 → 历史 / 历史之间）：整页重建并回到底部，
  // 不能沿用上一个会话的 scrollTop 和 stickToBottom 状态。
  window.resetConversation = function (key) {
    stickToBottom = true
    pendingFullRender = true
    render()
    var list = document.getElementById('list')
    if (!list) return
    list.scrollTop = list.scrollHeight
    requestAnimationFrame(function () {
      list.scrollTop = list.scrollHeight
    })
    setTimeout(function () {
      if (stickToBottom) list.scrollTop = list.scrollHeight
    }, 120)
  }


  // 右滑开历史：位移由原生用屏幕坐标算（网页里的 clientX 会被页面自身的平移抵消），
  // 网页只上报两件只有 DOM 知道的事：
  //   1) 这次按下落在哪个元素上、它还能不能朝某个方向横滑（代码块 / 表格 / 公式）；
  //   2) 当前有没有非空选区（有选区时把手势让给系统选择手柄）。
  function installGestureContext(list) {
    // 找到这次按下所在的"可横滑容器"：代码块 / 表格 / 公式块。
    // 代码块的语言栏（.md-code-bar）是 <pre> 的兄弟节点，点它也算在代码块里。
    function scrollerOf(node) {
      if (!node || !node.closest) return null
      var el = node.closest(
        'pre.md-code-block, .markdown-table-wrapper, .ds-markdown-math-block'
      )
      if (el) return el
      var bar = node.closest('.md-code-bar')
      if (bar && bar.nextElementSibling && bar.nextElementSibling.matches('pre.md-code-block')) {
        return bar.nextElementSibling
      }
      return null
    }

    function reportSelection() {
      var sel = window.getSelection && window.getSelection()
      var selected = !!(sel && sel.rangeCount > 0 && !sel.isCollapsed)
      if (window.AndroidHost && window.AndroidHost.setSelectionState) {
        window.AndroidHost.setSelectionState(selected)
      }
      // 选区矩形：给原生浮动菜单定位做兜底（Chromium 自带回调拿不到时用）
      if (window.AndroidHost && window.AndroidHost.setSelectionRect) {
        if (selected) {
          var r = sel.getRangeAt(0).getBoundingClientRect()
          window.AndroidHost.setSelectionRect(r.left, r.top, r.right, r.bottom)
        } else {
          window.AndroidHost.setSelectionRect(0, 0, 0, 0)
        }
      }
    }

    function reportContext(target) {
      var scroller = scrollerOf(target)
      var back = false
      var forward = false
      if (scroller) {
        var maxScroll = scroller.scrollWidth - scroller.clientWidth
        back = maxScroll > 0 && scroller.scrollLeft > 1
        forward = maxScroll > 0 && scroller.scrollLeft < maxScroll - 1
      }
      if (window.AndroidHost && window.AndroidHost.setGestureContext) {
        window.AndroidHost.setGestureContext(back, forward)
      }
      reportSelection()
    }

    document.addEventListener(
      'touchstart',
      function (e) {
        if (e.touches.length !== 1) return
        reportContext(e.target)
      },
      { capture: true, passive: true }
    )
    document.addEventListener('selectionchange', reportSelection)
  }

  // 动作条点击桥 / 用户消息长按菜单 / 选区朗读工具
  function installMessageInteractions(list) {
    list.addEventListener('click', function (e) {
      var el = e.target.closest && e.target.closest('[data-action]')
      if (!el) return
      var action = el.getAttribute('data-action')
      var msg = el.closest('.msg')
      var id = msg && msg.getAttribute('data-id')
      if (!action || !id) return
      if (action === 'citation') {
        // 引用只上报给原生弹来源卡片，不直接跳网页
        e.preventDefault()
        if (window.AndroidHost && window.AndroidHost.messageAction) {
          var group = el.getAttribute('data-cite-group') || ''
          window.AndroidHost.messageAction(id, 'citation:' + group)
        }
        return
      }
      if (action === 'toggle-select') {
        toggleSelect(id)
        return
      }
      if (action === 'toggle-prompt') {
        var shell = el.closest('.bubble-shell')
        if (!shell || !shell.classList.contains('is-long')) return
        var expanded = shell.classList.toggle('expanded')
        var promptId = shell.getAttribute('data-prompt-id') || ''
        if (promptId) expandedPrompts[promptId] = expanded
        el.setAttribute('aria-expanded', expanded ? 'true' : 'false')
        el.setAttribute('aria-label', expanded ? L.collapsePrompt : L.expandPrompt)
        suppressStickOnce = true
        updateOverlays()
        requestAnimationFrame(function () {
          el.scrollIntoView({ block: 'nearest' })
        })
        return
      }
      if (window.AndroidHost && window.AndroidHost.messageAction) {
        window.AndroidHost.messageAction(id, action)
      }
    })

    // 用户气泡长按：弹原生菜单（复制 / 修改并创建分支）
    var timer = null
    var downX = 0
    var downY = 0
    function cancelPress() {
      if (timer) {
        clearTimeout(timer)
        timer = null
      }
    }

    list.addEventListener(
      'touchstart',
      function (e) {
        if (e.touches.length !== 1) return
        var bubble = e.target.closest && e.target.closest('.msg.user')
        if (!bubble) return
        if (e.target.closest && e.target.closest('.bubble-toggle')) return
        var t = e.touches[0]
        downX = t.clientX
        downY = t.clientY
        var id = bubble.getAttribute('data-id')
        timer = setTimeout(function () {
          timer = null
          // 菜单贴着手指落点弹（而不是固定贴气泡顶部）
          if (window.AndroidHost && window.AndroidHost.userMessageMenu) {
            window.AndroidHost.userMessageMenu(id, downX, downY)
          }
        }, 480)
      },
      { passive: true }
    )
    list.addEventListener(
      'touchmove',
      function (e) {
        if (!timer || e.touches.length !== 1) return
        var t = e.touches[0]
        if (Math.abs(t.clientX - downX) > 10 || Math.abs(t.clientY - downY) > 10) cancelPress()
      },
      { passive: true }
    )
    list.addEventListener('touchend', cancelPress, { passive: true })
    list.addEventListener('touchcancel', cancelPress, { passive: true })
    list.addEventListener('contextmenu', function (e) {
      if (e.target.closest && e.target.closest('.msg.user')) e.preventDefault()
    })
  }

  // 选区朗读：从选区起点读到这条消息结尾（系统菜单「朗读」用）
  window.__selectionTail = function () {
    var sel = window.getSelection && window.getSelection()
    if (!sel || sel.rangeCount === 0 || sel.isCollapsed) return { text: '', id: '' }
    var range = sel.getRangeAt(0)
    var start = range.startContainer
    var el = start && start.nodeType === 1 ? start : start && start.parentElement
    var msg = el && el.closest ? el.closest('.msg') : null
    var mid = msg ? msg.getAttribute('data-id') : ''
    if (!msg) return { text: sel.toString(), id: '' }
    var full = msg.querySelector('.body') || msg.querySelector('.bubble') || msg
    try {
      var tail = document.createRange()
      tail.setStart(range.startContainer, range.startOffset)
      tail.setEnd(full, full.childNodes.length)
      return { text: tail.toString(), id: mid }
    } catch (err) {
      return { text: sel.toString(), id: mid }
    }
  }

  // 原生回到前台时问一句：页内条数和原生对不上，说明这份页面被系统回收过，需要重发。
  window.__needsMessages = function (count) {
    var list = document.getElementById('list')
    if (!list) return true
    return list.children.length !== count
  }

  window.clearSelection = function () {
    var sel = window.getSelection && window.getSelection()
    if (sel && sel.removeAllRanges) sel.removeAllRanges()
  }


  // ——— 右侧滚动指示条 + 回到底部按钮 ———
  var hideScrollbarTimer = 0
  function ensureOverlays() {
    var list = document.getElementById('list')
    if (!list || document.getElementById('scrollThumb')) return
    var thumb = document.createElement('div')
    thumb.id = 'scrollThumb'
    thumb.className = 'scroll-thumb'
    var jump = document.createElement('button')
    jump.id = 'jumpBottom'
    jump.className = 'jump-bottom'
    jump.type = 'button'
    jump.setAttribute('aria-label', L.backToBottom)
    // 官方 ic_chevron_down_outline_20 的几何（20 画框、1.5 线宽）
    jump.innerHTML =
      '<svg class="jump-arrow" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.5">' +
      '<path d="M4.375 8.19L8.728 12.539C9.258 13.068 9.523 13.333 9.844 13.384C9.947 13.401 10.053 13.401 10.156 13.384C10.477 13.333 10.742 13.068 11.272 12.539L15.625 8.19"/></svg>' +
      '<span class="jump-ring"></span>'
    jump.addEventListener('click', function () { window.scrollToBottom() })
    document.body.appendChild(thumb)
    document.body.appendChild(jump)
  }

  function updateOverlays() {
    ensureOverlays()
    var list = document.getElementById('list')
    var thumb = document.getElementById('scrollThumb')
    var jump = document.getElementById('jumpBottom')
    if (!list || !thumb || !jump) return
    var max = list.scrollHeight - list.clientHeight
    var overscroll = max > 24
    // 滚动指示条：只在能滚动时显示，长度按视口/内容比例
    if (overscroll) {
      var ratio = list.clientHeight / list.scrollHeight
      var h = Math.max(24, Math.round(list.clientHeight * ratio))
      var top = Math.round((list.scrollTop / max) * (list.clientHeight - h))
      thumb.style.height = h + 'px'
      thumb.style.transform = 'translateY(' + top + 'px)'
    }
    // 回到底部：不在底部时出现（含生成中内容超出的情况）
    var atBottom = max - list.scrollTop < 24
    jump.classList.toggle('show', overscroll && !atBottom)
    jump.classList.toggle('generating', generating)
  }

  function flashScrollbar() {
    var thumb = document.getElementById('scrollThumb')
    if (!thumb) return
    thumb.classList.add('visible')
    clearTimeout(hideScrollbarTimer)
    hideScrollbarTimer = setTimeout(function () {
      thumb.classList.remove('visible')
    }, 1200)
  }

  window.setReadingMessage = function (id) {
    window.__readingId = id || ''
    var list = document.getElementById('list')
    if (!list) return
    var icons = list.querySelectorAll('.msg .actions .icon[data-action="speak"]')
    for (var i = 0; i < icons.length; i++) {
      var msg = icons[i].closest('.msg')
      var mine = msg && msg.getAttribute('data-id')
      if (id && mine === id) icons[i].classList.add('speaking')
      else icons[i].classList.remove('speaking')
    }
  }

  document.addEventListener('DOMContentLoaded', function () {
    var list = document.getElementById('list')
    installGestureContext(list)
    installMessageInteractions(list)
    list.addEventListener('scroll', function () {
      stickToBottom = list.scrollHeight - list.scrollTop - list.clientHeight < 24
      updateOverlays()
      flashScrollbar()
    })
    // 分享选择：勾选/取消，分享模式下屏蔽消息动作条点击
    list.addEventListener('click', function (e) {
      var box = e.target.closest && e.target.closest('.share-check')
      if (box) {
        e.preventDefault()
        e.stopPropagation()
        var msg = box.closest('.msg')
        var id = msg && msg.getAttribute('data-id')
        if (id) {
          shareSelected[id] = !shareSelected[id]
          shareDecorate()
          shareUpdate()
        }
        return
      }
      if (shareMode && e.target.closest && e.target.closest('.actions')) {
        e.preventDefault()
        e.stopPropagation()
      }
    }, true)

    // 图片/公式等异步撑高后，如果本来贴在底部，补一次贴底
    list.addEventListener('load', function (e) {
      if (e.target && e.target.tagName === 'IMG' && stickToBottom) {
        list.scrollTop = list.scrollHeight
      }
    }, true)
    // 思考折叠：本地先切，再把状态同步给原生
    list.addEventListener('click', function (e) {
      var head = e.target.closest && e.target.closest('.reasoning-head')
      if (!head) return
      var beforeTop = head.getBoundingClientRect().top
      head.classList.toggle('open')
      var body = head.nextElementSibling
      if (body) body.classList.toggle('show')
      // 展开/收起后标题本身不该移动：被滚动锚定挪走时补回来，
      // 否则点一下标题，整段内容会跳一下（看起来像底部闪了一块颜色）
      var afterTop = head.getBoundingClientRect().top
      if (afterTop !== beforeTop) list.scrollTop += afterTop - beforeTop
      suppressStickOnce = true

      // 同步给原生：只改本地 class 的话，任何一次 setMessages 重渲染都会按旧的展开态
      // 把内容收回去（看起来就像"展开到一半被截断"）
      var msg = head.closest('.msg')
      var id = msg && msg.getAttribute('data-id')
      if (id) pendingToggleId = id
      if (id && window.AndroidHost && window.AndroidHost.messageAction) {
        window.AndroidHost.messageAction(id, 'reasoning')
      }
    })
    if (window.AndroidHost && window.AndroidHost.onReady) window.AndroidHost.onReady()
  })
})()
