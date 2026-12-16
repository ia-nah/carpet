__config() -> {
  'scope' -> 'global',
  'stay_loaded' -> true,
  'commands' -> {
    'spawn <name>'  -> 'spawn_bot',
    'follow <name>' -> 'follow',
    'stop <name>'   -> 'stop_bot',
    'kill <name>'   -> 'kill_bot'
  },
  'arguments' -> { 'name' -> {'type' -> 'term'} }
};

// ---------- Réglages ----------
global_distance_arret  = 2.5;  // le bot s'arrête à cette distance de toi
global_distance_sprint = 8;    // il sprinte au-delà
global_distance_tp     = 32;   // il se téléporte au-delà (ou si autre dimension)
global_ticks_inversion = 30;   // bloqué depuis 1,5 s : il change de côté pour contourner
global_ticks_tp        = 100;  // bloqué depuis 5 s : il se téléporte
global_intervalle      = 2;    // vérification tous les 2 ticks

global_following = {};
global_etat = {};

// ---------- Commandes ----------

// Fait apparaître le bot à ta position, avec ton orientation
spawn_bot(name) -> (
  p = player();
  run(str('player %s spawn at %.2f %.2f %.2f facing %.1f %.1f in %s',
      name, p~'x', p~'y', p~'z', p~'yaw', p~'pitch', p~'dimension'))
);

// Le bot suit celui qui a tapé la commande
follow(name) -> (
  global_following:name = player()~'name';
  global_etat:name = {'dernier' -> null, 'bloque' -> 0, 'cote' -> 'left', 'nage' -> false};
  _tick(name)
);

stop_bot(name) -> (
  delete(global_following, name);
  delete(global_etat, name);
  _cmd(name, 'stop')
);

kill_bot(name) -> (
  delete(global_following, name);
  delete(global_etat, name);
  _cmd(name, 'kill')
);

// ---------- Outils ----------

_cmd(name, action) -> run(str('player %s %s', name, action));

// Vrai si le bloc à cette position empêche de passer
_bloque(x, y, z) -> blocks_movement([floor(x), floor(y), floor(z)]);

_eau(x, y, z) -> liquid([floor(x), floor(y), floor(z)]);

_tp(name, cible) -> (
  [cx, cy, cz] = cible~'pos';
  run(str('execute in %s run tp %s %.2f %.2f %.2f', cible~'dimension', name, cx, cy, cz));
  st = global_etat:name;
  st:'bloque' = 0;
  st:'dernier' = null
);

// ---------- Boucle principale ----------

_tick(name) -> (
  if (!has(global_following, name), return());
  bot = player(name);
  cible = player(global_following:name);
  if (!bot || !cible,
    schedule(20, '_tick', name);
    return()
  );
  st = global_etat:name;

  [bx, by, bz] = bot~'pos';
  [cx, cy, cz] = cible~'pos';
  dx = cx - bx;
  dz = cz - bz;
  dh = sqrt(dx*dx + dz*dz);
  dist = sqrt(dh*dh + (cy - by)*(cy - by));

  // Trop loin ou pas dans la même dimension : téléportation
  if (bot~'dimension' != cible~'dimension' || dist > global_distance_tp,
    _tp(name, cible);
    schedule(10, '_tick', name);
    return()
  );

  // Nage : saute en continu tant qu'il est dans l'eau
  dans_eau = _eau(bx, by + 0.1, bz) || _eau(bx, by + 1.1, bz);
  if (dans_eau && !st:'nage', _cmd(name, 'jump continuous'); st:'nage' = true);
  if (!dans_eau && st:'nage', _cmd(name, 'jump once'); st:'nage' = false);

  // Regarde vers toi
  _cmd(name, str('look at %.2f %.2f %.2f', cx, cy + 1.6, cz));

  // Assez proche : il s'arrête
  if (dist <= global_distance_arret,
    _cmd(name, 'move');
    _cmd(name, 'unsprint');
    st:'bloque' = 0;
    st:'dernier' = null;
    schedule(global_intervalle, '_tick', name);
    return()
  );

  // Est-ce qu'il avance vraiment ?
  if (st:'dernier' != null,
    [lx, ly, lz] = st:'dernier';
    bouge = sqrt((bx - lx)*(bx - lx) + (bz - lz)*(bz - lz));
    if (bouge < 0.05,
      st:'bloque' = st:'bloque' + global_intervalle,
      st:'bloque' = 0
    )
  );
  st:'dernier' = [bx, by, bz];

  // Bloqué trop longtemps : téléportation
  if (st:'bloque' >= global_ticks_tp,
    _tp(name, cible);
    schedule(10, '_tick', name);
    return()
  );
  // Bloqué un moment : on essaie l'autre côté
  if (st:'bloque' > 0 && st:'bloque' % global_ticks_inversion == 0,
    st:'cote' = if (st:'cote' == 'left', 'right', 'left')
  );

  // Ce qu'il y a juste devant lui (dans ta direction)
  if (dh < 0.1, dh = 0.1);
  fx = bx + dx / dh * 0.8;
  fz = bz + dz / dh * 0.8;
  pieds   = _bloque(fx, by + 0.1, fz);
  tete    = _bloque(fx, by + 1.1, fz);
  dessus  = _bloque(fx, by + 2.1, fz) || _bloque(bx, by + 2.1, bz);
  marche  = pieds && !tete && !dessus;     // obstacle d'1 bloc : on saute
  mur     = tete || (pieds && dessus);     // obstacle de 2 blocs : on contourne
  trou    = !dans_eau && cy > by - 2
            && !_bloque(fx, by - 0.9, fz) && !_bloque(fx, by - 1.9, fz)
            && !_bloque(fx, by - 2.9, fz) && !_eau(fx, by - 0.9, fz);  // chute de 3+ blocs : on évite
  sol     = bot~'on_ground';

  // Déplacement : on remet à zéro puis on choisit
  _cmd(name, 'move');
  if (!trou, _cmd(name, 'move forward'));
  if (mur || trou || st:'bloque' >= 6, _cmd(name, 'move ' + st:'cote'));

  if (dist > global_distance_sprint && !trou && !mur,
    _cmd(name, 'sprint'),
    _cmd(name, 'unsprint')
  );

  // Saut : marche d'un bloc, ou coincé sur place
  if (sol && !dans_eau && (marche || st:'bloque' >= 6), _cmd(name, 'jump'));

  schedule(global_intervalle, '_tick', name)
);
