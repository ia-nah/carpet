// zones.sc - configurable zone triggers
//
// Each zone has:
//   - two corners (from / to) and a dimension
//   - one or more trigger blocks
//   - the block faces that count: top, bottom, north, south, east, west (all by default)
//   - a list of commands run when a player inside the zone touches one of those blocks
//   - a repeat delay: 0 = once per contact, N = every N ticks while touching
//   - a color for the particle outline drawn by /zones show
//
// Commands run as "execute as <player> at @s run ...",
// so @s = the player and ~ ~ ~ = their position. %player% is replaced by their name.
//
// Data: world/scripts/zones.data/zones.json

__config() -> {
    'scope' -> 'global',
    'stay_loaded' -> true,
    'command_permission' -> 'ops',
    'commands' -> {
        '' -> 'cmd_help',
        'help' -> 'cmd_help',
        'list' -> 'cmd_list',
        'info <zone>' -> 'cmd_info',
        'add <name> <from> <to> <block>' -> 'cmd_add_zone',
        'remove <zone>' -> 'cmd_remove_zone',
        'rename <zone> <name>' -> 'cmd_rename_zone',
        'corners <zone> <from> <to>' -> 'cmd_corners',
        'dimension <zone> <dimension>' -> 'cmd_dimension',
        'block add <zone> <block>' -> 'cmd_block_add',
        'block remove <zone> <block>' -> 'cmd_block_remove',
        'face set <zone> <face>' -> 'cmd_face_set',
        'face add <zone> <face>' -> 'cmd_face_add',
        'face remove <zone> <face>' -> 'cmd_face_remove',
        'command add <zone> <command>' -> 'cmd_command_add',
        'command remove <zone> <index>' -> 'cmd_command_remove',
        'command clear <zone>' -> 'cmd_command_clear',
        'repeat <zone> <ticks>' -> 'cmd_repeat',
        'show <zone> <seconds>' -> 'cmd_show',
        'color <zone> <color>' -> 'cmd_color'
    },
    'arguments' -> {
        'name' -> {'type' -> 'term', 'suggest' -> []},
        'zone' -> {'type' -> 'term', 'suggester' -> _(args) -> keys(global_zones)},
        'from' -> {'type' -> 'pos'},
        'to' -> {'type' -> 'pos'},
        'block' -> {'type' -> 'block'},
        'face' -> {'type' -> 'term', 'options' -> ['top', 'bottom', 'north', 'south', 'east', 'west', 'sides', 'all']},
        'command' -> {'type' -> 'text'},
        'index' -> {'type' -> 'int', 'min' -> 1, 'suggest' -> [1]},
        'ticks' -> {'type' -> 'int', 'min' -> 0, 'suggest' -> [0, 20, 100]},
        'seconds' -> {'type' -> 'int', 'min' -> 1, 'max' -> 3600, 'suggest' -> [10, 30, 60]},
        'color' -> {'type' -> 'term', 'options' -> ['red', 'orange', 'yellow', 'lime', 'green', 'cyan', 'blue', 'purple', 'pink', 'white', 'gray', 'black']}
    }
};

// ---------- data ----------

global_zones = {};
global_state = {};   // 'player|zone' -> tick of last trigger
global_show = {};    // 'player|zone' -> id of the outline currently displayed
global_show_id = 0;
// outline colors for /zones show, as dust particle 'red green blue' values (0 to 1)
global_colors = {
    'red' -> '1 0.2 0.2',
    'orange' -> '1 0.5 0',
    'yellow' -> '1 1 0.2',
    'lime' -> '0.5 1 0.2',
    'green' -> '0 0.6 0.1',
    'cyan' -> '0.2 1 1',
    'blue' -> '0.2 0.4 1',
    'purple' -> '0.6 0.2 1',
    'pink' -> '1 0.4 0.8',
    'white' -> '1 1 1',
    'gray' -> '0.5 0.5 0.5',
    'black' -> '0 0 0'
};

z_norm(s) -> replace(str(s), '^minecraft:', '');

z_save() -> write_file('zones', 'json', global_zones);

// dust particle for a zone's outline (1.20.4 syntax: dust <red> <green> <blue> <size>)
z_particle(zn) -> (
    rgb = global_colors:(zn:'color');
    if(rgb == null, rgb = global_colors:'red');
    'dust ' + rgb + ' 1.5'
);

z_all_faces() -> ['top', 'bottom', 'north', 'south', 'east', 'west'];

// 'all' and 'sides' are shortcuts for several faces
z_expand_faces(face) -> if(face == 'all', z_all_faces(),
                           face == 'sides', ['north', 'south', 'east', 'west'],
                           [face]);

z_load() -> (
    d = read_file('zones', 'json');
    if(d == null,
        // first run: recreate the original moss zone
        global_zones = {
            'moss' -> {
                'from' -> [-31, 25, -103],
                'to' -> [-7, -60, -131],
                'dim' -> 'overworld',
                'blocks' -> ['moss_block'],
                'faces' -> ['top', 'bottom', 'north', 'south', 'east', 'west'],
                'commands' -> ['tp @s -17 22 -130'],
                'color' -> 'red',
                'repeat' -> 0
            }
        };
        z_save(),
        global_zones = d;
        // repair lists broken by older versions, add faces to zones saved before faces existed
        for(values(global_zones),
            if(type(_:'blocks') != 'list', put(_, 'blocks', []));
            if(type(_:'commands') != 'list', put(_, 'commands', []));
            if(type(_:'faces') != 'list', put(_, 'faces', z_all_faces()))
        )
    )
);

z_load();

z_get(name) -> (
    zn = global_zones:name;
    if(zn == null, print(format('r Unknown zone: ' + name)); return(null));
    // repair lists broken by older versions
    if(type(zn:'blocks') != 'list', put(zn, 'blocks', []));
    if(type(zn:'commands') != 'list', put(zn, 'commands', []));
    if(type(zn:'faces') != 'list', put(zn, 'faces', z_all_faces()));
    zn
);

// ---------- detection ----------

z_in_zone(p, zn) -> (
    c = map(pos(p), floor(_));
    a = zn:'from';
    b = zn:'to';
    all(range(3), c:_ >= min(a:_, b:_) && c:_ <= max(a:_, b:_))
);

// Which face of the block at (bx, by, bz) the player's hitbox is touching.
// Returns a face name, 'inside' (the player is inside a block they can walk into),
// or null (only touching an edge or a corner: no contact).
z_face(x, y, z, hw, h, bx, by, bz) -> (
    eps = 0.001;
    ox = x + hw > bx + eps && x - hw < bx + 1 - eps;
    oy = y + h > by + eps && y < by + 1 - eps;
    oz = z + hw > bz + eps && z - hw < bz + 1 - eps;
    if(ox && oy && oz,
            // hitbox inside the block's space: partial block (slab, carpet...) or non-solid block
            if(y > by + eps, 'top',
               y < by - eps && y + h < by + 1 - eps, 'bottom',
               'inside'),
       ox && oz, if(y >= by + 1 - eps, 'top', 'bottom'),
       oy && oz, if(x + hw <= bx + eps, 'west', 'east'),
       ox && oy, if(z + hw <= bz + eps, 'north', 'south'),
       null)
);

z_touches(p, zn) -> (
    blocks = zn:'blocks';
    faces = zn:'faces';
    [x, y, z] = pos(p);
    hw = query(p, 'width') / 2;
    // query(p, 'height') is always the standing height, so use the real pose
    pose = query(p, 'pose');
    h = if(pose == 'crouching', 1.5,
           pose == 'swimming' || pose == 'fall_flying' || pose == 'spin_attack', 0.6,
           pose == 'sleeping', 0.2,
           1.8);
    mg = 0.05;   // how close to a face counts as touching it
    // __on_tick runs in the overworld: read the blocks in the player's own dimension
    in_dimension(p,
        volume(x - hw - mg, y - mg, z - hw - mg,
               x + hw + mg, y + h + mg, z + hw + mg,
               if((blocks ~ z_norm(_)) != null,
                   f = z_face(x, y, z, hw, h, _x, _y, _z);
                   f == 'inside' || (f != null && (faces ~ f) != null),
                   false)) > 0
    )
);

z_fire(p, zn) -> (
    name = query(p, 'name');
    for(zn:'commands',
        cmd = replace(_, '%player%', name);
        run('execute as ' + name + ' at @s run ' + cmd)
    )
);

__on_tick() -> (
    if(length(global_zones) == 0, return());
    t = tick_time();
    for(player('all'),
        p = _;
        if(query(p, 'gamemode') != 'spectator',
            dim = z_norm(query(p, 'dimension'));
            pname = query(p, 'name');
            for(pairs(global_zones),
                [zname, zn] = _;
                key = pname + '|' + zname;
                if(z_norm(zn:'dim') == dim
                   && length(zn:'commands') > 0
                   && z_in_zone(p, zn)
                   && z_touches(p, zn),
                    last = global_state:key;
                    if(last == null || (zn:'repeat' > 0 && t - last >= zn:'repeat'),
                        put(global_state, key, t);
                        z_fire(p, zn)
                    ),
                    delete(global_state, key)
                )
            )
        )
    )
);

// ---------- commands ----------

cmd_help() -> (
    print(format('b Zones - commands:'));
    for([
        '/zones list',
        '/zones info <zone>',
        '/zones add <name> <corner1> <corner2> <block>',
        '/zones remove <zone>',
        '/zones rename <zone> <new name>',
        '/zones corners <zone> <corner1> <corner2>',
        '/zones dimension <zone> <dimension>',
        '/zones block add|remove <zone> <block>',
        '/zones face set|add|remove <zone> <top|bottom|north|south|east|west|sides|all>',
        '/zones command add <zone> <command>',
        '/zones command remove <zone> <index>',
        '/zones command clear <zone>',
        '/zones repeat <zone> <ticks>   (0 = once per contact)',
        '/zones show <zone> <seconds>   (outline the zone with particles)',
        '/zones color <zone> <color>   (outline color)'
    ], print(format('y ' + _)))
);

cmd_list() -> (
    if(length(global_zones) == 0, print('No zones.'); return());
    for(pairs(global_zones),
        [zname, zn] = _;
        print(format('y ' + zname, 'g  - ' + join(', ', zn:'blocks') + ' - ' + length(zn:'commands') + ' command(s)'))
    )
);

cmd_info(zone) -> (
    zn = z_get(zone);
    if(zn == null, return());
    print(format('b Zone ' + zone));
    print('  Corner 1: ' + join(' ', zn:'from'));
    print('  Corner 2: ' + join(' ', zn:'to'));
    print('  Dimension: ' + zn:'dim');
    print('  Blocks: ' + join(', ', zn:'blocks'));
    print('  Faces: ' + join(', ', zn:'faces'));
    print('  Color: ' + if(zn:'color' == null, 'red', zn:'color'));
    print('  Repeat: ' + if(zn:'repeat' > 0, zn:'repeat' + ' ticks', 'once per contact'));
    print('  Commands:');
    if(length(zn:'commands') == 0, print('    (none)'));
    for(zn:'commands', print('    ' + (_i + 1) + '. ' + _))
);

cmd_add_zone(name, from, to, block) -> (
    if(has(global_zones, name), print(format('r Zone ' + name + ' already exists.')); return());
    p = player();
    dim = if(p != null, z_norm(query(p, 'dimension')), 'overworld');
    global_zones:name = {
        'from' -> map(from, floor(_)),
        'to' -> map(to, floor(_)),
        'dim' -> dim,
        'blocks' -> [z_norm(block)],
        'faces' -> z_all_faces(),
        'commands' -> [],
        'color' -> 'red',
        'repeat' -> 0
    };
    z_save();
    print(format('l Zone ' + name + ' created (' + dim + '). Add a command with /zones command add ' + name + ' ...'))
);

cmd_remove_zone(zone) -> (
    if(z_get(zone) == null, return());
    delete(global_zones, zone);
    z_save();
    print(format('l Zone ' + zone + ' removed.'))
);

cmd_rename_zone(zone, name) -> (
    zn = z_get(zone);
    if(zn == null, return());
    if(has(global_zones, name), print(format('r Zone ' + name + ' already exists.')); return());
    global_zones:name = zn;
    delete(global_zones, zone);
    z_save();
    print(format('l Zone ' + zone + ' renamed to ' + name + '.'))
);

cmd_corners(zone, from, to) -> (
    zn = z_get(zone);
    if(zn == null, return());
    put(zn, 'from', map(from, floor(_)));
    put(zn, 'to', map(to, floor(_)));
    z_save();
    print(format('l Corners of ' + zone + ' updated.'))
);

cmd_dimension(zone, dimension) -> (
    zn = z_get(zone);
    if(zn == null, return());
    put(zn, 'dim', z_norm(dimension));
    z_save();
    print(format('l Dimension of ' + zone + ': ' + z_norm(dimension)))
);

cmd_block_add(zone, block) -> (
    zn = z_get(zone);
    if(zn == null, return());
    b = z_norm(block);
    l = zn:'blocks';
    if((l ~ b) != null, print(format('r ' + b + ' is already in ' + zone + '.')); return());
    put(l, null, b);
    z_save();
    print(format('l Block ' + b + ' added to ' + zone + '.'))
);

cmd_block_remove(zone, block) -> (
    zn = z_get(zone);
    if(zn == null, return());
    b = z_norm(block);
    l = zn:'blocks';
    i = l ~ b;
    if(i == null, print(format('r ' + b + ' is not in ' + zone + '.')); return());
    delete(l, i);
    z_save();
    print(format('l Block ' + b + ' removed from ' + zone + '.'))
);

cmd_face_set(zone, face) -> (
    zn = z_get(zone);
    if(zn == null, return());
    put(zn, 'faces', z_expand_faces(face));
    z_save();
    print(format('l Faces of ' + zone + ': ' + join(', ', zn:'faces')))
);

cmd_face_add(zone, face) -> (
    zn = z_get(zone);
    if(zn == null, return());
    l = zn:'faces';
    for(z_expand_faces(face), if((l ~ _) == null, put(l, null, _)));
    z_save();
    print(format('l Faces of ' + zone + ': ' + join(', ', l)))
);

cmd_face_remove(zone, face) -> (
    zn = z_get(zone);
    if(zn == null, return());
    l = zn:'faces';
    for(z_expand_faces(face),
        i = l ~ _;
        if(i != null, delete(l, i))
    );
    z_save();
    if(length(l) == 0,
        print(format('r ' + zone + ' has no faces left: it will not trigger until you add one.')),
        print(format('l Faces of ' + zone + ': ' + join(', ', l)))
    )
);

cmd_command_add(zone, command) -> (
    zn = z_get(zone);
    if(zn == null, return());
    c = replace(command, '^/', '');
    l = zn:'commands';
    put(l, null, c);
    z_save();
    print(format('l Command ' + length(zn:'commands') + ' added to ' + zone + ': ' + c))
);

cmd_command_remove(zone, index) -> (
    zn = z_get(zone);
    if(zn == null, return());
    if(index > length(zn:'commands'), print(format('r No command #' + index + '.')); return());
    l = zn:'commands';
    delete(l, index - 1);
    z_save();
    print(format('l Command #' + index + ' removed from ' + zone + '.'))
);

cmd_command_clear(zone) -> (
    zn = z_get(zone);
    if(zn == null, return());
    put(zn, 'commands', []);
    z_save();
    print(format('l Commands of ' + zone + ' cleared.'))
);

cmd_repeat(zone, ticks) -> (
    zn = z_get(zone);
    if(zn == null, return());
    put(zn, 'repeat', ticks);
    z_save();
    print(format('l Repeat of ' + zone + ': ' + if(ticks > 0, ticks + ' ticks', 'once per contact')))
);

// ---------- outline ----------

// Draws the outline once, then schedules itself again every 10 ticks until 'left' runs out.
z_show_step(zone, pname, id, left) -> (
    key = pname + '|' + zone;
    zn = global_zones:zone;
    // stop if the zone is gone or a newer /zones show replaced this one
    if(zn == null || global_show:key != id, return());
    p = player(pname);
    if(p == null, delete(global_show, key); return());
    // particles are sent straight to the player: only draw while they are in the zone's dimension
    if(z_norm(query(p, 'dimension')) == z_norm(zn:'dim'),
        a = zn:'from';
        b = zn:'to';
        lo = map(range(3), min(a:_, b:_));
        hi = map(range(3), max(a:_, b:_) + 1);
        particle_box(z_particle(zn), lo, hi, 0.5, p)
    );
    if(left > 1,
        schedule(10, 'z_show_step', zone, pname, id, left - 1),
        delete(global_show, key)
    )
);

cmd_color(zone, color) -> (
    zn = z_get(zone);
    if(zn == null, return());
    put(zn, 'color', color);
    z_save();
    print(format('l Color of ' + zone + ': ' + color))
);

cmd_show(zone, seconds) -> (
    zn = z_get(zone);
    if(zn == null, return());
    p = player();
    if(p == null, print(format('r /zones show must be run by a player.')); return());
    pname = query(p, 'name');
    global_show_id += 1;
    put(global_show, pname + '|' + zone, global_show_id);
    z_show_step(zone, pname, global_show_id, seconds * 2);
    print(format('l Showing ' + zone + ' for ' + seconds + ' s.'));
    if(z_norm(query(p, 'dimension')) != z_norm(zn:'dim'),
        print(format('y ' + zone + ' is in ' + zn:'dim' + ': go there to see it.'))
    )
);
