{
  "schema_version": 1,
  "quilt_loader": {
    "group": "{{package}}",
    "id": "{{mod_id}}",
    "version": "${version}",
    "metadata": {
      "name": "{{mod_name}}",
      "description": "{{description}}",
      "contributors": {
        "{{author}}": "Owner"
      },
      "license": "{{license}}"
    },
    "intermediate_mappings": "net.fabricmc:intermediary",
    "entrypoints": {
      "init": "{{package}}.{{class_name}}"
    },
    "depends": [
      { "id": "quilt_loader", "versions": ">={{loader_version}}" },
      { "id": "quilted_fabric_api", "versions": "*" },
      { "id": "minecraft", "versions": ">={{mc_version}}" }
    ]
  }
}
