modLoader="javafml"
loaderVersion="{{loader_range}}"
license="{{license}}"

[[mods]]
modId="{{mod_id}}"
version="${mod_version}"
displayName="{{mod_name}}"
authors="{{author}}"
description="{{description}}"

[[dependencies.{{mod_id}}]]
    modId="forge"
    mandatory=true
    versionRange="{{forge_range}}"
    ordering="NONE"
    side="BOTH"

[[dependencies.{{mod_id}}]]
    modId="minecraft"
    mandatory=true
    versionRange="{{mc_range}}"
    ordering="NONE"
    side="BOTH"
