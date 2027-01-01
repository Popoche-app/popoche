// Service de Popoche : rend l'appli installable et montre les rappels à l'heure, même appli fermée.
// Les pages viennent d'internet ; une copie de la page d'ouverture sert quand il n'y a pas de réseau.
// Le serveur n'envoie qu'un « réveil » vide : le texte des rappels est gardé ici, sur l'appareil.
self.addEventListener('install', function () { self.skipWaiting(); });
var PAGE = 'popoche-page-2';
self.addEventListener('activate', function (e) { e.waitUntil(caches.delete('popoche-page-1').catch(function () {}).then(function () { return self.clients.claim(); })); });
// « Partager › Popoche » depuis l'appli d'un magasin : le ticket (PDF ou image) est gardé un instant ici, puis lu par Popoche
self.addEventListener('fetch', function (e) {
  var u = new URL(e.request.url);
  // sans réseau : la page de Popoche s'ouvre quand même (elle montre la copie de la semaine gardée sur l'appareil)
  if (e.request.method === 'GET' && e.request.mode === 'navigate' && u.origin === self.location.origin) {
    var accueil = u.pathname === new URL('./', self.registration.scope).pathname;
    var reseau = fetch(accueil ? new Request('./', { cache: 'no-cache' }) : e.request).then(function (r) {
      if (!r.ok || !accueil) return r;
      var c = r.clone();
      return caches.open(PAGE).then(function (k) { return k.put('./', c); }).then(function () { return r; }, function () { return r; });
    });
    e.waitUntil(reseau.catch(function () {}));
    var gardee = function () { return caches.open(PAGE).then(function (k) { return k.match('./'); }).catch(function () { return null; }); };
    // la page neuve d'abord (une correction arrive dès la première ouverture) ; si le réseau traîne plus d'une seconde, celle gardée
    var lent = new Promise(function (ok) { setTimeout(ok, 1000); }).then(function () { return accueil ? gardee() : null; }).then(function (c) { return c || reseau; });
    e.respondWith(Promise.race([reseau, lent]).catch(function () { return gardee().then(function (r) { return r || Response.error(); }); }));
    return;
  }
  if (e.request.method !== 'POST' || !/\/partage$/.test(u.pathname)) return;   // le reste : réseau normal
  e.respondWith(e.request.formData().then(function (f) {
    var fichiers = f.getAll('fichier').filter(function (x) { return x && typeof x !== 'string' && x.size > 0; }).slice(0, 6);
    var texte = [f.get('titre'), f.get('texte'), f.get('lien')].filter(function (x) { return x && typeof x === 'string'; }).join('\n');
    return ecrire('partage', { quand: Date.now(), fichiers: fichiers, fichier: fichiers[0] || null, nom: (fichiers[0] && fichiers[0].name) || '', texte: texte });
  }).catch(function () {}).then(function () {
    return Response.redirect(new URL('./?partage=1', self.registration.scope).href, 303);
  }));
});

function base() {
  return new Promise(function (ok, ko) {
    var r = indexedDB.open('popoche-rappels', 1);
    r.onupgradeneeded = function () { r.result.createObjectStore('kv'); };
    r.onsuccess = function () { ok(r.result); };
    r.onerror = function () { ko(r.error); };
  });
}
function lire(k) { return base().then(function (db) { return new Promise(function (ok) { var q = db.transaction('kv').objectStore('kv').get(k); q.onsuccess = function () { ok(q.result); }; q.onerror = function () { ok(null); }; }); }); }
function ecrire(k, v) { return base().then(function (db) { return new Promise(function (ok) { var t = db.transaction('kv', 'readwrite'); t.objectStore('kv').put(v, k); t.oncomplete = function () { ok(); }; t.onerror = function () { ok(); }; }); }); }

// ---- messages de Popoche : le réveil est vide, le texte se lit ici avec l'empreinte de l'adresse de notification ----
var SERVEUR = 'https://script.google.com/macros/s/AKfycbxs0bJEQ4PJ9DM1Ss451XkXcDXs9_2xWefnweq4DRVboZHgzhYHGBHR87U_vhzxHXCO/exec';
function empreinte(t) {
  return crypto.subtle.digest('SHA-256', new TextEncoder().encode(t)).then(function (b) {
    return Array.prototype.map.call(new Uint8Array(b), function (x) { return ('0' + x.toString(16)).slice(-2); }).join('');
  });
}
// vrai si au moins un nouveau message a été montré
function montrerMessages() {
  var chercher = function (cle) {
    return Promise.race([fetch(SERVEUR + '?api=message&k=' + cle, { credentials: 'omit', cache: 'no-store' }).then(function (r) { return r.json(); }), new Promise(function (ok, ko) { setTimeout(function () { ko(new Error('lent')); }, 12000); })]);
  };
  return lire('messages').then(function (oui) {
    if (!oui) return false;   // cet appareil ne reçoit pas les messages : rien à demander
    return self.registration.pushManager.getSubscription().then(function (sub) {
      return sub ? empreinte(sub.endpoint) : null;
    }).then(function (cle) {
      return cle ? chercher(cle).catch(function () { return chercher(cle); }) : null;
    }).then(function (r) {
      return lire('msgVus').then(function (vus) {
        vus = vus || {};
        var neufs = ((r && r.m) || []).filter(function (m) { return m && m.id && m.texte && !vus[m.id]; });
        if (!neufs.length) return false;
        Object.keys(vus).forEach(function (k) { if (Number(k) < Date.now() - 7 * 86400000) delete vus[k]; });
        neufs.forEach(function (m) { vus[m.id] = 1; });
        return ecrire('msgVus', vus).then(function () {
          return Promise.all(neufs.map(function (m) {
            return self.registration.showNotification((m.ouvrir === 'gerant' ? '' : '📣 ') + (m.titre || 'Popoche'), { body: m.texte, tag: 'message-' + m.id, icon: 'icone-192.png', data: { ouvrir: m.ouvrir === 'gerant' ? 'gerant' : 'message' } });
          }));
        }).then(function () { return true; });
      });
    });
  }).catch(function () { return false; });
}

function montrerRappels() {
  return Promise.all([lire('rappels'), lire('ouvertLe'), lire('montres'), lire('pris')]).then(function (r) {
    var liste = r[0] || [], ouvert = r[1] || 0, montres = r[2] || {}, pris = r[3] || {}, dejaPris = false;
    var maintenant = Date.now();
    var dus = liste.filter(function (x) {
      // un médicament se rappelle encore jusqu'à 4 h après (téléphone éteint), le reste 30 minutes
      if (montres[x.id] || x.quand > maintenant + 90000 || x.quand < maintenant - (x.medic ? 240 : 30) * 60000) return false;
      if (x.medic && pris[x.medic]) { dejaPris = true; montres[x.id] = maintenant; return false; }   // déjà noté « pris »
      // « c'est l'heure de commencer » : seulement si l'appli n'a pas été ouverte depuis le rappel de 15 min avant
      return !(x.lie && ouvert > x.lie);
    });
    Object.keys(montres).forEach(function (k) { if (montres[k] < maintenant - 3 * 86400000) delete montres[k]; });
    // le rappel et sa relance en retard ensemble (téléphone rallumé) : un seul suffit
    var vusMedic = {};
    dus = dus.filter(function (x) { if (!x.medic) return true; if (vusMedic[x.medic]) { montres[x.id] = maintenant; return false; } vusMedic[x.medic] = true; return true; });
    if (!dus.length) {
      // rien à rappeler : c'est peut-être un message ; sinon le navigateur exige une note discrète, une seule fois
      return montrerMessages().then(function (montre) { return montre ? null : self.registration.getNotifications().then(function (n) {
        if (n.length) return null;
        return self.registration.showNotification('Popoche', { body: dejaPris ? '💊 ✅' : 'Ton menu du jour t’attend 🍲', tag: 'popoche', silent: true, icon: 'icone-192.png' });
      }); });
    }
    dus.forEach(function (x) { montres[x.id] = maintenant; });
    return ecrire('montres', montres).then(function () {
      return Promise.all(dus.map(function (x) {
        var o = { body: (x.medic && x.quand < maintenant - 10 * 60000 && x.prevu ? x.prevu + ' ' : '') + x.texte, tag: x.medic || x.id, renotify: true, icon: 'icone-192.png', data: { ouvrir: x.ouvrir || '', medic: x.medic || '' } };
        if (x.medic) { o.requireInteraction = true; o.actions = [{ action: 'pris', title: x.bouton || '✅' }]; }
        return self.registration.showNotification(x.titre, o);
      }));
    });
  });
}
self.addEventListener('push', function (e) { e.waitUntil(montrerRappels()); });

// toucher un rappel ouvre Popoche sur la bonne recette
self.addEventListener('notificationclick', function (e) {
  e.notification.close();
  var medic = e.notification.data && e.notification.data.medic;
  // « ✅ Pris » : noté ici, et dans Popoche si elle est ouverte (sinon à la prochaine ouverture)
  if (e.action === 'pris' && medic) {
    e.waitUntil(lire('pris').then(function (p) { p = p || {}; p[medic] = Date.now(); return ecrire('pris', p).then(function () { return self.clients.matchAll({ type: 'window', includeUncontrolled: true }); }).then(function (l) { l.forEach(function (c) { c.postMessage({ type: 'popoche-pris', pris: p }); }); }); }));
    return;
  }
  var ouvrir = (e.notification.data && e.notification.data.ouvrir) || '';
  e.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(function (liste) {
    for (var i = 0; i < liste.length; i++) {
      var c = liste[i];
      if (c.url.indexOf('/popoche/') >= 0 && 'focus' in c) {
        c.postMessage({ type: 'popoche-ouvrir', ouvrir: ouvrir });
        return c.focus();
      }
    }
    return self.clients.openWindow('./' + (ouvrir ? '?ouvrir=' + encodeURIComponent(ouvrir) : ''));
  }));
});
