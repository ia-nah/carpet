// moss_tp.sc
// Renvoie en -17 22 -130 tout joueur situé entre (-31 25 -103) et (-7 -60 -131)
// qui touche un minecraft:moss_block (dessous, sur les côtés ou au-dessus).

__config() -> {'scope' -> 'global', 'stay_loaded' -> true};

global_dim  = 'overworld';          // dimension concernée
global_min  = [-31, -60, -131];     // coin min de la zone (x, y, z)
global_max  = [-7, 25, -103];       // coin max de la zone (x, y, z)
global_dest = '-17 22 -130';        // destination du tp

// Le joueur est-il dans la zone ?
in_zone(p) -> (
    [x, y, z] = map(pos(p), floor(_));
    x >= global_min:0 && x <= global_max:0
    && y >= global_min:1 && y <= global_max:1
    && z >= global_min:2 && z <= global_max:2
);

// Le joueur touche-t-il un bloc de mousse ?
// On scanne la hitbox du joueur, légèrement agrandie (0.05 bloc de chaque côté).
touches_moss(p) -> (
    [x, y, z] = pos(p);
    w = query(p, 'width') / 2 + 0.05;
    h = query(p, 'height');
    volume(x - w, y - 0.05, z - w,
           x + w, y + h + 0.05, z + w,
           str(_) == 'moss_block') > 0
);

__on_tick() -> (
    for(player('all'),
        if(query(_, 'dimension') == global_dim
           && query(_, 'gamemode') != 'spectator'
           && in_zone(_)
           && touches_moss(_),
            run(str('execute in minecraft:%s run tp %s %s', global_dim, query(_, 'name'), global_dest))
        )
    )
);
