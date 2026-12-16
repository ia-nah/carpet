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

global_following = {};

// Fait apparaître le bot à ta position, avec ton orientation
spawn_bot(name) -> (
  p = player();
  run(str('player %s spawn at %.2f %.2f %.2f facing %.1f %.1f in %s',
      name, p~'x', p~'y', p~'z', p~'yaw', p~'pitch', p~'dimension'))
);

// Le bot suit celui qui a tapé la commande
follow(name) -> (
  global_following:name = player()~'name';
  _tick(name)
);

_tick(name) -> (
  if (!has(global_following, name), return());
  bot = player(name);
  cible = player(global_following:name);
  if (bot && cible,
    d = cible~'pos' - bot~'pos';
    dist = sqrt(reduce(d, _a + _*_, 0));
    run(str('player %s look at %.2f %.2f %.2f',
        name, cible~'x', cible~'y' + 1.6, cible~'z'));
    if (dist > 3,
      run(str('player %s move forward', name)),
      run(str('player %s stop', name))
    )
  );
  schedule(5, '_tick', name)   // recommence tous les 5 ticks
);

stop_bot(name) -> (
  delete(global_following, name);
  run(str('player %s stop', name))
);

kill_bot(name) -> (
  delete(global_following, name);
  run(str('player %s kill', name))
);
