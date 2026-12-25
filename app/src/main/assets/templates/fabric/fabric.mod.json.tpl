{
  "schemaVersion": 1,
  "id": "{{mod_id}}",
  "version": "${version}",
  "name": "{{mod_name}}",
  "description": "{{description}}",
  "authors": ["{{author}}"],
  "contact": {},
  "license": "{{license}}",
  "environment": "*",
  "entrypoints": {
    "main": ["{{package}}.{{class_name}}"],
    "client": ["{{package}}.client.{{class_name}}Client"]
  },
  "mixins": ["{{mod_id}}.mixins.json"],
  "depends": {
    "fabricloader": ">={{loader_version}}",
    "minecraft": "~{{mc_version}}",
    "java": ">={{java_version}}",
    "fabric-api": "*"
  }
}
