# Docker engine and Compose plugin from Docker's official APT repository.
class hostbase::docker {

  require hostbase::baseline

  file { '/etc/apt/keyrings':
    ensure => directory,
    owner  => 'root',
    group  => 'root',
    mode   => '0755',
  }

  exec { 'docker-gpg-key':
    command => '/bin/bash -c "curl -fsSL https://download.docker.com/linux/ubuntu/gpg | gpg --dearmor -o /etc/apt/keyrings/docker.gpg"',
    creates => '/etc/apt/keyrings/docker.gpg',
    path    => ['/usr/bin', '/bin', '/usr/sbin', '/sbin'],
    require => File['/etc/apt/keyrings'],
  }

  exec { 'docker-key-perms':
    command => '/bin/chmod 0644 /etc/apt/keyrings/docker.gpg',
    unless  => '/usr/bin/test -r /etc/apt/keyrings/docker.gpg',
    require => Exec['docker-gpg-key'],
  }

  exec { 'docker-apt-repo':
    command => '/bin/bash -c \'echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo $VERSION_CODENAME) stable" > /etc/apt/sources.list.d/docker.list\'',
    creates => '/etc/apt/sources.list.d/docker.list',
    path    => ['/usr/bin', '/bin', '/usr/sbin', '/sbin'],
    require => Exec['docker-key-perms'],
    notify  => Exec['apt-update-docker'],
  }

  exec { 'apt-update-docker':
    command     => '/usr/bin/apt-get update -y',
    refreshonly => true,
  }

  $docker_packages = [
    'docker-ce',
    'docker-ce-cli',
    'containerd.io',
    'docker-buildx-plugin',
    'docker-compose-plugin',
  ]

  package { $docker_packages:
    ensure  => installed,
    require => [Exec['docker-apt-repo'], Exec['apt-update-docker']],
  }

  file { '/etc/docker':
    ensure  => directory,
    owner   => 'root',
    group   => 'root',
    mode    => '0755',
    require => Package['docker-ce'],
  }

  file { '/etc/docker/daemon.json':
    ensure  => file,
    owner   => 'root',
    group   => 'root',
    mode    => '0644',
    content => "{\n  \"log-driver\": \"json-file\",\n  \"log-opts\": { \"max-size\": \"10m\", \"max-file\": \"3\" },\n  \"live-restore\": true\n}\n",
    require => File['/etc/docker'],
    notify  => Service['docker'],
  }

  service { 'docker':
    ensure  => running,
    enable  => true,
    require => Package['docker-ce'],
  }

  # Allow the deploy user to drive docker without sudo on every task.
  exec { 'docker-group-ubuntu':
    command => '/usr/sbin/usermod -aG docker ubuntu',
    unless  => '/usr/bin/id -nG ubuntu | /bin/grep -qw docker',
    path    => ['/usr/bin', '/bin', '/usr/sbin', '/sbin'],
    require => Package['docker-ce'],
  }
}
