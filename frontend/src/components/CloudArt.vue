<template>
<svg class="cloud-art" viewBox="0 0 482 248" xmlns="http://www.w3.org/2000/svg" aria-hidden="true">
 <defs>
  <linearGradient id="ice" x1="0" y1="0" x2=".8" y2="1"><stop stop-color="#fff"/><stop offset=".6" stop-color="#f0faff"/><stop offset="1" stop-color="#9ac8ff"/></linearGradient>
  <linearGradient id="ocean" x1="0" x2="1" y1=".3" y2=".7"><stop stop-color="#83c9ff"/><stop offset=".5" stop-color="#417efa"/><stop offset="1" stop-color="#2444e6"/></linearGradient>
  <linearGradient id="gloss" x1="0" x2=".8" y1="0" y2="1"><stop stop-color="#a4f8ff"/><stop offset=".4" stop-color="#59b4ff"/><stop offset="1" stop-color="#3247f9"/></linearGradient>
  <linearGradient id="side"><stop stop-color="#477dff"/><stop offset=".47" stop-color="#73d6ff"/><stop offset=".55" stop-color="#3b79fa"/><stop offset="1" stop-color="#292cd8"/></linearGradient>
  <filter id="blur" x="-50%" y="-60%" width="200%" height="240%"><feGaussianBlur stdDeviation="12"/></filter>
  <pattern id="mesh" width="28" height="14" patternUnits="userSpaceOnUse"><path d="M0 7 14 0 28 7 14 14Z" fill="none" stroke="#719efa" stroke-width=".45"/><circle cx="14" r="1.1" fill="#6a9bff"/></pattern>
  <path id="tile" d="M-96 -4 -10 -45 Q0 -50 10 -45 L96 -4 Q104 0 96 4 L10 46 Q0 51 -10 46 L-96 4 Q-104 0 -96 -4Z"/>
  <g id="tray">
    <path d="M-100 0V12Q-100 16 -95 18L-10 59Q0 64 10 59L95 18Q100 16 100 12V0Z" fill="url(#side)"/>
    <use href="#tile" fill="url(#ocean)" stroke="#b4f3ff" stroke-width="1.2"/>
    <use href="#tile" fill="none" transform="scale(.86)" stroke="#ecfbff" opacity=".7"/>
    <path d="m27 43 54 -26" stroke="#5ef5ff" stroke-width="2.5" stroke-linecap="round"/>
    <path d="m-85 15 4 2m6 3 4 2m6 3 4 2" stroke="#fff" stroke-width="3" stroke-linecap="round"/>
  </g>
  <path id="thecloud" d="M-57 18C-84 17 -88 -20 -67 -29Q-61 -33 -53 -32C-50 -55 -32 -69 -11 -65Q15 -61 20 -34C35 -38 49 -26 48 -12Q70 -9 69 10Q68 31 46 31H-55Q-65 30 -57 18Z"/>
  <g id="cube"><path d="M-17 -10 0 -19 17 -10 0 -1Z" fill="url(#ice)"/><path d="M-17 -10 0 -1V18L-17 9Z" fill="url(#gloss)"/><path d="M17 -10 0 -1V18L17 9Z" fill="url(#ocean)"/></g>
  <g id="node"><circle r="6" fill="#a8c9ff"/><circle r="3.6" fill="#fff"/><circle r="2.2" fill="#4c80ff"/></g>
 </defs>
 <ellipse cx="266" cy="170" rx="199" ry="70" fill="url(#mesh)" opacity=".25"/>
 <g fill="none" stroke="#679cff" stroke-width="1.4" opacity=".68">
   <path d="M20 176 122 125H186M97 206l52 -27H244M263 129l117 -60h93M343 167h38l63 32h49M304 187h39l67 33"/>
   <path d="m68 88 112 57m173 -4 74 -39h74M388 42l-86 44" stroke-dasharray="4 4"/>
 </g>
 <use href="#node" x="97" y="206"/><use href="#node" x="122" y="125"/><use href="#node" x="411" y="220"/><use href="#node" x="380" y="69"/>
 <ellipse cx="256" cy="182" rx="98" ry="44" fill="#3764ef" opacity=".35" filter="url(#blur)"/>
 <use href="#tray" x="252" y="157"/><use href="#tray" x="252" y="135"/><use href="#tray" x="252" y="113"/>
 <use href="#tile" fill="url(#ice)" transform="translate(252,113) scale(.95)"/>
 <ellipse cx="249" cy="113" rx="57" ry="23" fill="#3274fd" filter="url(#blur)" opacity=".65"/>
 <g transform="translate(256 86) skewY(11)">
   <use href="#thecloud" x="13" y="-9" fill="url(#ocean)"/>
   <use href="#thecloud" x="7" y="-4" fill="url(#gloss)"/>
   <use href="#thecloud" fill="url(#ice)" stroke="white" stroke-width="2"/>
   <path d="M-7 -40Q-3 -17 17 -15Q-4 -11 -7 8Q-10 -11 -31 -15Q-10 -18 -7 -40" fill="url(#gloss)"/>
   <path d="M13 -45Q14 -36 23 -35Q14 -34 13 -25Q12 -34 3 -35Q12 -36 13 -45" fill="#6789fa"/>
 </g>
 <g transform="translate(130 77) skewY(-18)">
  <rect x="-35" y="-23" width="72" height="53" rx="9" fill="url(#ocean)"/>
  <rect x="-39" y="-26" width="72" height="53" rx="9" fill="url(#ice)" stroke="white" stroke-width="2"/>
  <path d="m-24 -8 10 9 -10 9M-6 11H13" stroke="#427dfb" stroke-width="5" fill="none" stroke-linecap="round" stroke-linejoin="round"/>
 </g>
 <g transform="translate(391,117)">
   <g v-for="n in [2,1,0]" :key="n" :transform="'translate(0 '+(n*15)+')'">
     <path d="M-29 0v12a29 11 0 0 0 58 0V0" fill="url(#side)"/>
     <ellipse rx="29" ry="11" fill="url(#ice)" stroke="white" stroke-width="1.5"/>
     <circle cx="-15" cy="15" r="2" fill="white"/>
   </g>
 </g>
 <use href="#cube" transform="translate(155,179) scale(.9)"/><use href="#cube" transform="translate(345,44) scale(.62)"/>
 <path d="M180 17v16m-8 -8h16m236 51v10m-5 -5h10M60 128v10m-5 -5h10" stroke="#588dfa" stroke-width="3" stroke-linecap="round"/>
</svg>
</template>
